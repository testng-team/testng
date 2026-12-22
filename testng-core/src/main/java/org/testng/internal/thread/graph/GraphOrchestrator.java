package org.testng.internal.thread.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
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
 * <p>When the executor service rejects a worker, or the task of a worker is cancelled before the
 * worker starts, the orchestrator keeps the exception in {@link #getFailures()}, tells the handler
 * for workers that never start, and marks the nodes of the worker finished. Then it runs the nodes
 * that are free. It calls the handler without its lock, on the thread that submitted or cancelled
 * the worker, once that thread has submitted the other free nodes. The nodes of the worker stay
 * running until the handler returns.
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
  private final BiConsumer<IWorker<T>, Throwable> notStartedHandler;
  private final CountDownLatch completed = new CountDownLatch(1);
  private final List<Throwable> failures = new ArrayList<>();
  private boolean graphCompleted;
  // Read by the tasks of this graph, on the threads of the pool, before a worker starts.
  private volatile boolean cancelled;
  // The tasks that this graph submitted and whose callback has not run yet. cancel() cancels them.
  private final IdentityHashMap<IWorker<T>, TestNGFutureTask<T>> outstanding =
      new IdentityHashMap<>();
  // True while runNodes() runs. A task that the executor service cancels inside execute() calls
  // afterExecute() on the same thread. That call must not start runNodes() again: a long chain of
  // such tasks would then use one stack frame per node. It asks the running loop to look for free
  // nodes again instead.
  private boolean scheduling;
  private boolean rescheduleRequested;
  // The workers that never start and that the handler has not got yet, with the exception that
  // tells why.
  private final Deque<Rejection<T>> rejections = new ArrayDeque<>();
  // Every worker that was ever queued for the handler. It is a safety net: an executor service that
  // keeps a task and still throws from execute() could run it later, after cancel(), and the task
  // would then report the worker a second time. The entries stay as long as the orchestrator, since
  // such a late report can come after the first one. That is one reference per worker that never
  // started, released with the orchestrator once the graph has run.
  private final Set<IWorker<T>> rejected = Collections.newSetFromMap(new IdentityHashMap<>());
  // Set while cancel() cancels the tasks, and removed when the outermost cancel() returns. Their
  // callbacks then leave the workers that never start to cancel(), which gives them to the handler
  // once every task is cancelled.
  private final ThreadLocal<Boolean> deferReports = new ThreadLocal<>();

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
    this(service, factory, graph, comparator, shutdownExecutorOnFinish, (worker, cause) -> {});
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
   * @param notStartedHandler gets each worker that never runs, with the exception that tells why:
   *     the exception of the executor service that rejects the worker, or a {@link
   *     TestNGFutureTask.CancelledBeforeStartException} for a task that is cancelled before its
   *     worker starts, or a {@link CancellationException} for a worker that {@link #cancel()} keeps
   *     from being submitted. The orchestrator calls it without its lock, on the thread that
   *     submitted or cancelled the worker, after that thread has submitted the other free nodes.
   *     The nodes of the worker stay running until the handler returns. So a dependent node starts
   *     only after the handler recorded why the node did not pass, and the graph finishes only
   *     after the handler returns. A handler that throws is kept in {@link #getFailures()}, and the
   *     nodes still finish.
   */
  public GraphOrchestrator(
      ExecutorService service,
      IThreadWorkerFactory<T> factory,
      IDynamicGraph<T> graph,
      @Nullable Comparator<T> comparator,
      boolean shutdownExecutorOnFinish,
      BiConsumer<IWorker<T>, Throwable> notStartedHandler) {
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
    reportRejectedWorkers();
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
    scheduling = true;
    try {
      submitFreeNodes(freeNodes);
    } finally {
      scheduling = false;
    }
    finishIfComplete();
  }

  private void submitFreeNodes(List<T> freeNodes) {
    List<T> nodes = freeNodes;
    while (!nodes.isEmpty()) {
      List<IWorker<T>> workers = factory.createWorkers(nodes);
      mapNodeToWorker(workers, nodes);

      // Mark every worker running before the first submission. A task that is cancelled at once
      // calls afterExecute on this thread, and that call must not find the other nodes free and
      // submit them a second time.
      for (IWorker<T> worker : workers) {
        mapNodeToParent(nodes);
        setStatus(worker, IDynamicGraph.Status.RUNNING);
      }
      for (IWorker<T> worker : workers) {
        if (cancelled) {
          // cancel() ran. Start no other worker, and report it as not started, so that its nodes
          // get a result and the graph can finish.
          queueNotStarted(worker, new CancellationException("The graph was cancelled"));
          continue;
        }
        // The task checks the flag again when a thread takes it, so that a worker that is still
        // queued when cancel() runs does not start.
        TestNGFutureTask<T> task =
            new TestNGFutureTask<>(worker, this::afterExecute, () -> !cancelled);
        outstanding.put(worker, task);
        try {
          service.execute(task);
        } catch (RuntimeException ex) {
          outstanding.remove(worker);
          failures.add(ex);
          // An executor service can cancel the task before it throws. The cancellation already
          // queued the worker for the handler, so do not report it a second time.
          if (!task.isCancelled()) {
            // The worker never runs. Its nodes stay running until the handler has got it, so that
            // a dependent node does not start before the handler recorded why the node did not
            // pass.
            queueNotStarted(worker, ex);
          }
        }
      }
      if (!rescheduleRequested) {
        break;
      }
      rescheduleRequested = false;
      nodes = graph.getFreeNodes();
      if (comparator != null) {
        nodes.sort(comparator);
      }
      handleThreadAffinity(nodes);
    }
  }

  /**
   * Gives each worker that never starts to the handler, without the lock, then finishes its nodes
   * and runs the nodes that are then free. The handler can take other locks and run listeners: the
   * other workers keep running and can be scheduled meanwhile. A call that holds the lock, such as
   * a callback that the executor service runs inside {@code execute}, leaves the workers to the
   * outer call.
   */
  private void reportRejectedWorkers() {
    if (internalLock.isHeldByCurrentThread()) {
      return;
    }
    while (true) {
      Rejection<T> rejection;
      try (AutoCloseableLock ignore = internalLock.lock()) {
        rejection = rejections.poll();
      }
      if (rejection == null) {
        return;
      }
      Throwable handlerFailure = null;
      try {
        notStartedHandler.accept(rejection.worker, rejection.cause);
      } catch (VirtualMachineError fatal) {
        throw fatal;
      } catch (Throwable thrown) {
        // A handler that throws must not stop the graph from finishing. A listener can throw an
        // AssertionError too. Keep the exception with the others, so that the caller can report it.
        handlerFailure = thrown;
      } finally {
        try (AutoCloseableLock ignore = internalLock.lock()) {
          if (handlerFailure != null) {
            failures.add(handlerFailure);
          }
          setStatus(rejection.worker, IDynamicGraph.Status.FINISHED);
          List<T> freeNodes = graph.getFreeNodes();
          if (comparator != null) {
            freeNodes.sort(comparator);
          }
          handleThreadAffinity(freeNodes);
          runNodes(freeNodes);
        }
      }
    }
  }

  private void queueNotStarted(IWorker<T> worker, Throwable cause) {
    if (rejected.add(worker)) {
      rejections.add(new Rejection<>(worker, cause));
    }
  }

  /**
   * Cancels the work of this graph, and only of this graph. The orchestrator starts no other
   * worker. It cancels the task of each worker that it submitted, and interrupts the workers that
   * run. The executor service keeps running, so a shared pool still runs the work of other graphs.
   *
   * <p>A worker that has not started never runs, and a worker that will not start is reported as
   * not started, as a rejected worker is. A worker that runs is reported when it returns. So each
   * node gets a result, and the graph finishes once every running worker returns.
   */
  public void cancel() {
    List<TestNGFutureTask<T>> tasks;
    try (AutoCloseableLock ignore = internalLock.lock()) {
      cancelled = true;
      tasks = new ArrayList<>(outstanding.values());
    }
    boolean nested = Boolean.TRUE.equals(deferReports.get());
    deferReports.set(true);
    try {
      for (TestNGFutureTask<T> task : tasks) {
        task.cancel(true);
      }
    } finally {
      if (!nested) {
        // Leave nothing behind on a pooled thread.
        deferReports.remove();
      }
    }
    if (!nested) {
      reportRejectedWorkers();
    }
  }

  private static final class Rejection<T> {
    final IWorker<T> worker;
    final Throwable cause;

    Rejection(IWorker<T> worker, Throwable cause) {
      this.worker = worker;
      this.cause = cause;
    }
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
      // The task has ended, or never runs. Keep no reference to it.
      outstanding.remove(r);
      if (t != null) {
        failures.add(t);
      }
      if (t instanceof TestNGFutureTask.CancelledBeforeStartException) {
        // The worker never runs, as when the executor service rejects it. See GITHUB-3842. Its
        // nodes stay running until the handler has got it, and nothing new is free.
        queueNotStarted(r, t);
      } else {
        // Do this in each case, on purpose. Set the status of the nodes of a worker that threw
        // too. Otherwise the graph never finishes and the run hangs. See GITHUB-3238.
        setStatus(r, computeStatus(r));
        if (scheduling) {
          // The task ended inside execute(), on the thread that runs runNodes(). Let that loop
          // submit the free nodes.
          rescheduleRequested = true;
        } else {
          List<T> freeNodes = graph.getFreeNodes();
          if (comparator != null) {
            freeNodes.sort(comparator);
          }
          handleThreadAffinity(freeNodes);
          runNodes(freeNodes);
        }
      }
    }
    if (!Boolean.TRUE.equals(deferReports.get())) {
      reportRejectedWorkers();
    }
  }

  private void finishIfComplete() {
    if (graphCompleted || graph.getNodeCount() == 0) {
      return;
    }
    if (graph.getNodeCount() == graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)) {
      graphCompleted = true;
      try {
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
