package org.testng.internal.thread.graph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import org.jspecify.annotations.Nullable;
import org.testng.IDynamicGraph;
import org.testng.internal.AutoCloseableLock;
import org.testng.internal.RuntimeBehavior;
import org.testng.thread.IThreadWorkerFactory;
import org.testng.thread.IWorker;

/**
 * Runs the nodes of an {@link IDynamicGraph} on an executor service, such as a {@link
 * ThreadPoolExecutor}. It first runs the nodes that are free. Each time a worker ends, it sets the
 * status of the nodes of the worker, and runs the nodes that are then free. The nodes become
 * finished, unless thread affinity is on and the worker did not complete. Then they become ready
 * again.
 *
 * <p>When the executor service rejects a worker, the orchestrator keeps the exception in {@link
 * #getFailures()}, tells the handler for workers that never start, and marks the nodes of the
 * worker finished. Then it runs the nodes that are free. The handler can return a follow-up task.
 * The orchestrator runs it on a thread of its own, without its lock, and the graph finishes only
 * after the task ends.
 *
 * <p>When the factory creates no worker for an empty list, a graph with no nodes starts no worker.
 * Then the graph never counts as finished, and the orchestrator does not shut down the executor
 * service. TestNG itself does not pass a graph with no nodes. {@code TestRunner} starts no
 * orchestrator for a {@code <test>} whose graph has no nodes. {@code TestNG} stops before it builds
 * the graph of the suites when there is no suite, and that graph has a node for each suite.
 *
 * @param <T> the type of the nodes.
 */
public class GraphOrchestrator<T> {
  private final ExecutorService service;
  private final IDynamicGraph<T> graph;
  private final Map<T, IWorker<T>> mapping = new ConcurrentHashMap<>();
  private final Map<T, T> upstream = new ConcurrentHashMap<>();
  private final @Nullable Comparator<T> comparator;
  private final IThreadWorkerFactory<T> factory;
  private final boolean shutdownExecutorOnFinish;
  private final BiFunction<IWorker<T>, Throwable, @Nullable Runnable> notStartedHandler;
  private final CountDownLatch completed = new CountDownLatch(1);
  private final List<Throwable> failures = new ArrayList<>();
  private boolean graphCompleted;
  // The follow-up tasks of rejected workers that have not ended. The graph does not finish before.
  private int pendingFollowUps;
  // Runs each follow-up task on a thread of its own. Created at the first one.
  private @Nullable ExecutorService followUps;

  private final AutoCloseableLock internalLock = new AutoCloseableLock();

  /**
   * Creates an orchestrator that shuts down the executor service when the graph finishes.
   *
   * @param service the executor service that runs the workers.
   * @param factory the factory that creates a worker for the free nodes.
   * @param graph the graph to run.
   * @param comparator the order in which to give the free nodes to the factory, or {@code null} for
   *     the order of the graph.
   */
  public GraphOrchestrator(
      ExecutorService service,
      IThreadWorkerFactory<T> factory,
      IDynamicGraph<T> graph,
      @Nullable Comparator<T> comparator) {
    this(service, factory, graph, comparator, true);
  }

  /**
   * Creates an orchestrator.
   *
   * @param service the executor service that runs the workers.
   * @param factory the factory that creates a worker for the free nodes.
   * @param graph the graph to run.
   * @param comparator the order in which to give the free nodes to the factory, or {@code null} for
   *     the order of the graph.
   * @param shutdownExecutorOnFinish whether to shut down the executor service when the graph
   *     finishes. Pass {@code false} when other code owns the executor and shares it, for example
   *     the global thread pool of a suite. Then the end of one graph does not shut down the pool
   *     while other graphs still use it. See GITHUB-3242.
   */
  public GraphOrchestrator(
      ExecutorService service,
      IThreadWorkerFactory<T> factory,
      IDynamicGraph<T> graph,
      @Nullable Comparator<T> comparator,
      boolean shutdownExecutorOnFinish) {
    this(service, factory, graph, comparator, shutdownExecutorOnFinish, (worker, cause) -> null);
  }

  /**
   * Creates an orchestrator that tells the caller about each worker that never starts.
   *
   * @param service the executor service that runs the workers.
   * @param factory the factory that creates a worker for the free nodes.
   * @param graph the graph to run.
   * @param comparator the order in which to give the free nodes to the factory, or {@code null} for
   *     the order of the graph.
   * @param shutdownExecutorOnFinish whether to shut down the executor service when the graph
   *     finishes. See {@link #GraphOrchestrator(ExecutorService, IThreadWorkerFactory,
   *     IDynamicGraph, Comparator, boolean)}.
   * @param notStartedHandler gets each worker that the executor service rejects, with the exception
   *     of the rejection. The orchestrator calls it with its lock held, before it marks the nodes
   *     of the worker finished, and so before a dependent node can start. The handler can record a
   *     result for the nodes, so that a dependent node sees that its upstream node did not pass. It
   *     must not wait for anything: the other workers cannot be scheduled meanwhile. It returns the
   *     rest of its work as a follow-up task, or {@code null}. The orchestrator runs each follow-up
   *     task on a daemon thread of its own, named {@code TestNG-not-started-worker}, and without
   *     its lock. So a task can wait for a worker that is still to be submitted, or for another
   *     task. It is not a thread of the executor service: a thread-local value of the pool threads
   *     is not there. The graph finishes after the last one ends. A follow-up task that throws is
   *     kept in {@link #getFailures()}.
   */
  public GraphOrchestrator(
      ExecutorService service,
      IThreadWorkerFactory<T> factory,
      IDynamicGraph<T> graph,
      @Nullable Comparator<T> comparator,
      boolean shutdownExecutorOnFinish,
      BiFunction<IWorker<T>, Throwable, @Nullable Runnable> notStartedHandler) {
    this.service = service;
    this.graph = graph;
    this.comparator = comparator;
    this.factory = factory;
    this.shutdownExecutorOnFinish = shutdownExecutorOnFinish;
    this.notStartedHandler = notStartedHandler;
  }

  /**
   * Starts the nodes of the graph that are free. It does not wait for them. Call {@link
   * #awaitCompletion} to wait.
   */
  public void run() {
    try (AutoCloseableLock ignore = internalLock.lock()) {
      List<T> freeNodes = graph.getFreeNodes();
      if (comparator != null) {
        freeNodes.sort(comparator);
      }
      runNodes(freeNodes);
    }
  }

  /**
   * Waits until each node of the graph is finished, or until the time-out runs out.
   *
   * @param timeout the longest time to wait.
   * @param unit the unit of {@code timeout}.
   * @return {@code true} when the graph finished, {@code false} when the time-out ran out first.
   *     For a graph with no nodes, it can return {@code false}. See the class javadoc.
   * @throws InterruptedException when the waiting thread is interrupted.
   */
  public boolean awaitCompletion(long timeout, TimeUnit unit) throws InterruptedException {
    return completed.await(timeout, unit);
  }

  /**
   * Returns the exceptions that ended a worker or rejected its submission, in the order in which
   * the orchestrator got them. {@link TestNGFutureTask} gives each one as the exception that wraps
   * what the worker threw. The orchestrator sets the status of the nodes of such a worker as for
   * any other worker. Without that, the graph never finishes and the run hangs. See GITHUB-3238. So
   * when the graph finishes, only this list shows that a worker failed. The caller can report the
   * exceptions from it. See GITHUB-3243.
   *
   * @return a copy of the list that does not change. It is empty when no worker failed.
   */
  public List<Throwable> getFailures() {
    try (AutoCloseableLock ignore = internalLock.lock()) {
      return List.copyOf(failures);
    }
  }

  private void runNodes(List<T> freeNodes) {
    List<T> nodes = freeNodes;
    while (!nodes.isEmpty()) {
      List<IWorker<T>> workers = factory.createWorkers(nodes);
      mapNodeToWorker(workers, nodes);

      boolean rejected = false;
      for (IWorker<T> worker : workers) {
        mapNodeToParent(nodes);
        setStatus(worker, IDynamicGraph.Status.RUNNING);
        try {
          TestNGFutureTask<T> task = new TestNGFutureTask<>(worker, this::afterExecute);
          service.execute(task);
        } catch (RuntimeException ex) {
          // The worker never runs. Tell the handler before the nodes are finished, so that a
          // dependent node does not start before the handler recorded why the node did not pass.
          failures.add(ex);
          reportNotStarted(worker, ex);
          setStatus(worker, IDynamicGraph.Status.FINISHED);
          rejected = true;
        }
      }
      if (!rejected) {
        break;
      }
      nodes = graph.getFreeNodes();
      if (comparator != null) {
        nodes.sort(comparator);
      }
      handleThreadAffinity(nodes);
    }
    finishIfComplete();
  }

  private void mapNodeToParent(List<T> freeNodes) {
    if (!RuntimeBehavior.enforceThreadAffinity()) {
      return;
    }
    for (T freeNode : freeNodes) {
      List<T> nodes = graph.getDependenciesFor(freeNode);
      nodes.forEach(eachNode -> upstream.put(eachNode, freeNode));
    }
  }

  private void afterExecute(IWorker<T> r, @Nullable Throwable t) {
    try (AutoCloseableLock ignore = internalLock.lock()) {
      if (t != null) {
        failures.add(t);
      }
      // Do this in each case, on purpose. Set the status of the nodes of a worker that threw too.
      // Otherwise the graph never finishes and the run hangs. See GITHUB-3238.
      setStatus(r, computeStatus(r));
      List<T> freeNodes = graph.getFreeNodes();
      if (comparator != null) {
        freeNodes.sort(comparator);
      }
      handleThreadAffinity(freeNodes);
      runNodes(freeNodes);
    }
  }

  private void reportNotStarted(IWorker<T> worker, Throwable cause) {
    @Nullable Runnable followUp;
    try {
      followUp = notStartedHandler.apply(worker, cause);
    } catch (VirtualMachineError fatal) {
      throw fatal;
    } catch (Throwable handlerFailure) {
      // A handler that throws must not stop the graph from finishing. Keep the exception with the
      // others, so that the caller can report it.
      failures.add(handlerFailure);
      return;
    }
    if (followUp == null) {
      return;
    }
    pendingFollowUps++;
    try {
      followUpExecutor().execute(() -> runFollowUp(followUp));
    } catch (RuntimeException notQueued) {
      pendingFollowUps--;
      failures.add(notQueued);
    }
  }

  private ExecutorService followUpExecutor() {
    ExecutorService executor = followUps;
    if (executor == null) {
      // A thread for each task that runs, so that a task that waits, for example for the lock of
      // its instance, does not hold up the others. A thread ends when it has nothing to run.
      executor =
          new ThreadPoolExecutor(
              0,
              Integer.MAX_VALUE,
              1,
              TimeUnit.SECONDS,
              new SynchronousQueue<>(),
              task -> {
                Thread thread = new Thread(task, "TestNG-not-started-worker");
                thread.setDaemon(true);
                return thread;
              });
      followUps = executor;
    }
    return executor;
  }

  private void runFollowUp(Runnable followUp) {
    Throwable failure = null;
    try {
      followUp.run();
    } catch (VirtualMachineError fatal) {
      throw fatal;
    } catch (Throwable thrown) {
      // A listener can throw an AssertionError too.
      failure = thrown;
    } finally {
      try (AutoCloseableLock ignore = internalLock.lock()) {
        if (failure != null) {
          failures.add(failure);
        }
        pendingFollowUps--;
        finishIfComplete();
      }
    }
  }

  private void finishIfComplete() {
    if (graphCompleted || graph.getNodeCount() == 0 || pendingFollowUps > 0) {
      return;
    }
    if (graph.getNodeCount() == graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)) {
      graphCompleted = true;
      try {
        ExecutorService executor = followUps;
        if (executor != null) {
          executor.shutdown();
        }
        if (shutdownExecutorOnFinish) {
          service.shutdown();
        }
      } finally {
        // Release the waiting thread even when shutdown() throws. No later call does it.
        completed.countDown();
      }
    }
  }

  private void handleThreadAffinity(List<T> freeNodes) {
    if (!RuntimeBehavior.enforceThreadAffinity()) {
      return;
    }
    for (T node : freeNodes) {
      T upstreamNode = upstream.get(node);
      if (upstreamNode == null) {
        continue;
      }
      IWorker<T> w = mapping.get(upstreamNode);
      if (w != null) {
        long threadId = w.getCurrentThreadId();
        if (threadId > 0) {
          mapping.put(node, new PhoneyWorker<>(threadId));
        }
      }
    }
  }

  private IDynamicGraph.Status computeStatus(IWorker<T> worker) {
    IDynamicGraph.Status status = IDynamicGraph.Status.FINISHED;
    if (RuntimeBehavior.enforceThreadAffinity() && !worker.completed()) {
      status = IDynamicGraph.Status.READY;
    }
    return status;
  }

  private void setStatus(IWorker<T> worker, IDynamicGraph.Status status) {
    try (AutoCloseableLock ignore = internalLock.lock()) {
      for (T m : worker.getTasks()) {
        graph.setStatus(m, status);
      }
    }
  }

  private void mapNodeToWorker(List<IWorker<T>> runnables, List<T> freeNodes) {
    if (!RuntimeBehavior.enforceThreadAffinity()) {
      return;
    }
    for (IWorker<T> runnable : runnables) {
      for (T freeNode : freeNodes) {
        IWorker<T> w = mapping.get(freeNode);
        if (w != null) {
          long current = w.getThreadIdToRunOn();
          runnable.setThreadIdToRunOn(current);
        }
        if (runnable.toString().contains(freeNode.toString())) {
          mapping.put(freeNode, runnable);
        }
      }
    }
  }
}
