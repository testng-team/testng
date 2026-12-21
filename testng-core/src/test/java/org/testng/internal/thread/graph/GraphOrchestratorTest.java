package org.testng.internal.thread.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.testng.IDynamicGraph;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.DynamicGraph;
import org.testng.internal.RuntimeBehavior;
import org.testng.thread.IThreadWorkerFactory;
import org.testng.thread.IWorker;

public class GraphOrchestratorTest {

  /**
   * A worker that throws -- typically because a listener threw -- still has to be marked finished,
   * or the graph never reaches its final state and the run hangs (see GITHUB-3238). That leaves the
   * orchestrator as the only place that ever sees the throwable, and it used to discard it, so the
   * cause of the failure was reachable only under a debugger. See GITHUB-3243.
   */
  @Test(description = "GITHUB-3243")
  public void ensureTheThrowableThatEndedAWorkerIsKept() throws InterruptedException {
    RuntimeException failure = new RuntimeException("Failed on purpose");
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    ExecutorService service = Executors.newSingleThreadExecutor();

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            freeNodes ->
                List.of(
                    new SampleWorker(
                        freeNodes,
                        () -> {
                          throw failure;
                        })),
            graph,
            null);
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS))
        .withFailMessage("a worker that throws must not stop the graph from finishing")
        .isTrue();
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED))
        .withFailMessage("the node of a worker that threw must still be marked finished")
        .isEqualTo(1);
    assertThat(orchestrator.getFailures())
        .withFailMessage("the throwable that ended the worker is the only trace of what went wrong")
        .hasSize(1);
    assertThat(orchestrator.getFailures().get(0))
        .isInstanceOf(ExecutionException.class)
        .hasCause(failure);
  }

  @Test(description = "GITHUB-3243")
  public void ensureAGraphThatRanCleanlyReportsNoFailure() throws InterruptedException {
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    ExecutorService service = Executors.newSingleThreadExecutor();

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service, freeNodes -> List.of(new SampleWorker(freeNodes, () -> {})), graph, null);
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(orchestrator.getFailures()).isEmpty();
  }

  @Test
  public void aRejectedWorkerFinishesItsNodesAndCompletesTheGraph() throws InterruptedException {
    RejectingExecutorService service = new RejectingExecutorService();
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    graph.addEdge(0, "b", "a");

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service, freeNodes -> List.of(new SampleWorker(freeNodes, () -> {})), graph, null);
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS))
        .withFailMessage("a rejected worker must not stop the graph from finishing")
        .isTrue();
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED))
        .withFailMessage("the nodes of a rejected worker must be marked finished")
        .isEqualTo(2);
    assertThat(orchestrator.getFailures())
        .hasSize(2)
        .allSatisfy(failure -> assertThat(failure).isInstanceOf(RejectedExecutionException.class));
    assertThat(service.executions()).isEqualTo(2);
    assertThat(service.shutdowns()).isEqualTo(1);
  }

  /**
   * The orchestrator does not know whether a node passed. It releases the dependents of a rejected
   * worker after the handler for workers that never start has run. {@code TestTaskExecutor} passes
   * a handler that records a skipped result, so a {@code dependsOnMethods} dependent is skipped.
   * {@code org.testng.concurrency.rejected.RejectedWorkerTest} checks that end to end.
   */
  @Test
  public void dependentsRunWhenAPredecessorSubmissionIsRejectedWithThreadAffinity()
      throws InterruptedException {
    String previous = System.getProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY);
    System.setProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY, "true");
    try {
      RejectOnceExecutorService service = new RejectOnceExecutorService();
      DynamicGraph<String> graph = new DynamicGraph<>();
      graph.addNode("a");
      graph.addNode("b");
      graph.addEdge(0, "b", "a");
      List<String> ran = new CopyOnWriteArrayList<>();

      GraphOrchestrator<String> orchestrator =
          new GraphOrchestrator<>(
              service, freeNodes -> List.of(new AffinityWorker(freeNodes, ran)), graph, null);
      orchestrator.run();

      assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS))
          .withFailMessage("a rejected predecessor must not stop its dependent from running")
          .isTrue();
      assertThat(ran).containsExactly("b");
      assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(2);
      assertThat(orchestrator.getFailures())
          .hasSize(1)
          .allSatisfy(
              failure -> assertThat(failure).isInstanceOf(RejectedExecutionException.class));
      assertThat(service.executions()).isEqualTo(2);
    } finally {
      if (previous == null) {
        System.clearProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY);
      } else {
        System.setProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY, previous);
      }
    }
  }

  /**
   * Some workers are accepted and still run when the executor rejects another one. Their callbacks
   * come on other threads, at the same time as the scheduling of the rejected worker. Each node is
   * submitted once, the handler hears about the rejected worker before its dependent starts, and
   * the graph completes once.
   */
  @Test(timeOut = 30_000, dataProvider = "notStartedModes")
  public void aRejectionAmongRunningWorkersSchedulesEachNodeOnceAndCompletesOnce(
      boolean cancelInsteadOfReject) throws InterruptedException {
    CountDownLatch rejectionSeen = new CountDownLatch(1);
    PartlyRejectingExecutorService service =
        new PartlyRejectingExecutorService("b", 3, cancelInsteadOfReject);
    DynamicGraph<String> graph = new DynamicGraph<>();
    for (String node : List.of("a", "b", "c", "d", "e")) {
      graph.addNode(node);
    }
    // e depends on a, which runs, and on b, which the executor rejects.
    graph.addEdge(0, "e", "a");
    graph.addEdge(0, "e", "b");
    List<String> events = new CopyOnWriteArrayList<>();
    IThreadWorkerFactory<String> factory =
        freeNodes -> {
          List<IWorker<String>> workers = new ArrayList<>();
          for (String node : freeNodes) {
            workers.add(
                new SampleWorker(
                    List.of(node),
                    () -> {
                      try {
                        // Keep a, c and d running until the rejection of b is handled.
                        assertThat(rejectionSeen.await(10, TimeUnit.SECONDS)).isTrue();
                      } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                      }
                      events.add("ran " + node);
                    }));
          }
          return workers;
        };

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            factory,
            graph,
            null,
            true,
            (worker, cause) -> {
              events.add("not started " + worker.getTasks());
              rejectionSeen.countDown();
            });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(service.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
    assertThat(service.submissions())
        .containsOnlyKeys("a", "b", "c", "d", "e")
        .allSatisfy((node, count) -> assertThat(count.get()).as(node).isEqualTo(1));
    assertThat(events)
        .containsExactlyInAnyOrder("not started [b]", "ran a", "ran c", "ran d", "ran e");
    assertThat(events.indexOf("not started [b]")).isLessThan(events.indexOf("ran e"));
    assertThat(events.indexOf("ran a")).isLessThan(events.indexOf("ran e"));
    assertThat(orchestrator.getFailures())
        .singleElement()
        .isInstanceOf(
            cancelInsteadOfReject
                ? TestNGFutureTask.CancelledBeforeStartException.class
                : RejectedExecutionException.class);
    assertThat(service.shutdowns()).isEqualTo(1);
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(5);
  }

  /**
   * The executor service either rejects the worker, or cancels its task before the worker starts.
   * The orchestrator handles both as a worker that never runs. See GITHUB-3842.
   */
  @DataProvider
  public Object[][] notStartedModes() {
    return new Object[][] {{false}, {true}};
  }

  /**
   * A task that is cancelled while its worker runs is reported when the worker returns. So a
   * dependent node does not start while its upstream worker still runs, and the graph completes
   * once. See GITHUB-3842.
   */
  @Test(timeOut = 30_000, description = "GITHUB-3842", dataProvider = "mayInterrupt")
  public void aTaskCancelledWhileItRunsReleasesItsDependentOnlyWhenItReturns(
      boolean mayInterruptIfRunning) throws InterruptedException {
    AtomicBoolean interrupted = new AtomicBoolean();
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    List<String> events = new CopyOnWriteArrayList<>();
    List<TestNGFutureTask<?>> tasks = new CopyOnWriteArrayList<>();
    AtomicInteger shutdowns = new AtomicInteger();
    ExecutorService pool = Executors.newFixedThreadPool(2);
    ExecutorService service =
        new AbstractExecutorService() {
          @Override
          public void execute(Runnable command) {
            tasks.add((TestNGFutureTask<?>) command);
            pool.execute(command);
          }

          @Override
          public void shutdown() {
            shutdowns.incrementAndGet();
            pool.shutdown();
          }

          @Override
          public List<Runnable> shutdownNow() {
            return pool.shutdownNow();
          }

          @Override
          public boolean isShutdown() {
            return pool.isShutdown();
          }

          @Override
          public boolean isTerminated() {
            return pool.isTerminated();
          }

          @Override
          public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            return pool.awaitTermination(timeout, unit);
          }
        };
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("e");
    graph.addEdge(0, "e", "a");
    IThreadWorkerFactory<String> factory =
        freeNodes -> {
          List<IWorker<String>> workers = new ArrayList<>();
          for (String node : freeNodes) {
            workers.add(
                new SampleWorker(
                    List.of(node),
                    () -> {
                      if (node.equals("a")) {
                        started.countDown();
                        // Ignore the cancellation and the interruption, as a test method that
                        // does not check for them.
                        boolean released = false;
                        while (!released) {
                          try {
                            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                            released = true;
                          } catch (InterruptedException e) {
                            interrupted.set(true);
                          }
                        }
                        events.add("a returned");
                      } else {
                        events.add("ran " + node);
                      }
                    }));
          }
          return workers;
        };
    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            factory,
            graph,
            null,
            true,
            (worker, cause) -> events.add("not started " + worker.getTasks()));
    orchestrator.run();
    assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

    assertThat(tasks.get(0).cancel(mayInterruptIfRunning)).isTrue();
    assertThat(orchestrator.awaitCompletion(200, TimeUnit.MILLISECONDS))
        .withFailMessage("the graph must not complete while the cancelled worker still runs")
        .isFalse();
    assertThat(events).isEmpty();

    release.countDown();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
    assertThat(events).containsExactly("a returned", "ran e");
    assertThat(tasks).hasSize(2);
    assertThat(orchestrator.getFailures())
        .singleElement()
        .isInstanceOf(CancellationException.class)
        .isNotInstanceOf(TestNGFutureTask.CancelledBeforeStartException.class);
    assertThat(shutdowns.get()).isEqualTo(1);
    assertThat(interrupted.get()).isEqualTo(mayInterruptIfRunning);
  }

  @DataProvider
  public Object[][] mayInterrupt() {
    return new Object[][] {{false}, {true}};
  }

  /**
   * An executor service can cancel each task inside {@code execute()}. Each cancellation calls back
   * the orchestrator on the same thread, and frees the next node of a chain. The orchestrator must
   * not submit that node from inside the callback, or a long chain uses one group of stack frames
   * per node and ends with a {@link StackOverflowError}.
   */
  @Test(timeOut = 60_000)
  public void aLongChainOfTasksCancelledInsideExecuteDoesNotRecurse() throws Exception {
    int length = 2_000;
    DynamicGraph<String> graph = new DynamicGraph<>();
    for (int i = 0; i < length; i++) {
      graph.addNode("n" + i);
      if (i > 0) {
        graph.addEdge(0, "n" + i, "n" + (i - 1));
      }
    }
    AtomicInteger executions = new AtomicInteger();
    ExecutorService service =
        new AbstractExecutorService() {
          private volatile boolean shutdown;

          @Override
          public void execute(Runnable command) {
            executions.incrementAndGet();
            ((Future<?>) command).cancel(false);
          }

          @Override
          public void shutdown() {
            shutdown = true;
          }

          @Override
          public List<Runnable> shutdownNow() {
            shutdown = true;
            return List.of();
          }

          @Override
          public boolean isShutdown() {
            return shutdown;
          }

          @Override
          public boolean isTerminated() {
            return shutdown;
          }

          @Override
          public boolean awaitTermination(long timeout, TimeUnit unit) {
            return shutdown;
          }
        };
    List<String> notStarted = new CopyOnWriteArrayList<>();
    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            freeNodes -> List.of(new SampleWorker(freeNodes, () -> {})),
            graph,
            null,
            true,
            (worker, cause) -> notStarted.addAll(worker.getTasks()));
    AtomicReference<Throwable> thrown = new AtomicReference<>();
    // A small stack makes the recursion fail at once, whatever the default stack size is.
    Thread scheduler =
        new Thread(
            null,
            () -> {
              try {
                orchestrator.run();
              } catch (Throwable t) {
                thrown.set(t);
              }
            },
            "chain-scheduler",
            256 * 1024);
    scheduler.start();
    scheduler.join(TimeUnit.SECONDS.toMillis(50));

    assertThat(thrown.get()).isNull();
    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(executions.get()).isEqualTo(length);
    assertThat(notStarted).hasSize(length).doesNotHaveDuplicates();
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(length);
  }

  /**
   * An executor service can cancel a task and then throw {@link RejectedExecutionException}. The
   * cancellation already reported the worker, so the rejection must not report it again.
   */
  @Test(timeOut = 30_000)
  public void aTaskCancelledThenRejectedIsReportedOnce() throws InterruptedException {
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    graph.addEdge(0, "b", "a");
    ExecutorService service =
        new AbstractExecutorService() {
          @Override
          public void execute(Runnable command) {
            ((Future<?>) command).cancel(false);
            throw new RejectedExecutionException("cancelled, then rejected");
          }

          @Override
          public void shutdown() {}

          @Override
          public List<Runnable> shutdownNow() {
            return List.of();
          }

          @Override
          public boolean isShutdown() {
            return false;
          }

          @Override
          public boolean isTerminated() {
            return false;
          }

          @Override
          public boolean awaitTermination(long timeout, TimeUnit unit) {
            return false;
          }
        };
    List<String> notStarted = new CopyOnWriteArrayList<>();
    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            freeNodes -> List.of(new SampleWorker(freeNodes, () -> {})),
            graph,
            null,
            true,
            (worker, cause) -> notStarted.addAll(worker.getTasks()));
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(notStarted).containsExactly("a", "b");
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(2);
  }

  /**
   * The handler of a rejected worker runs without the lock of the orchestrator, after the other
   * free nodes are submitted. So it can wait for a worker that is submitted after the rejection. A
   * dependent of the rejected worker starts only after the handler returns.
   */
  @Test(timeOut = 30_000)
  public void theHandlerCanWaitForALaterWorkerAndDependentsWaitForTheHandler()
      throws InterruptedException {
    CountDownLatch laterRan = new CountDownLatch(1);
    List<String> events = new CopyOnWriteArrayList<>();
    PartlyRejectingExecutorService service = new PartlyRejectingExecutorService("a", 2, false);
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    graph.addNode("c");
    graph.addEdge(0, "c", "a");

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            perNode(
                node ->
                    () -> {
                      events.add("ran " + node);
                      if ("b".equals(node)) {
                        laterRan.countDown();
                      }
                    }),
            graph,
            null,
            true,
            (worker, cause) -> {
              try {
                if (laterRan.await(10, TimeUnit.SECONDS)) {
                  events.add("handler saw b");
                }
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              events.add("handler done");
            });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(events).containsExactly("ran b", "handler saw b", "handler done", "ran c");
    assertThat(orchestrator.getFailures())
        .singleElement()
        .isInstanceOf(RejectedExecutionException.class);
    assertThat(service.shutdowns()).isEqualTo(1);
  }

  /** A handler that throws does not stop the graph, and its exception is kept. */
  @Test(timeOut = 30_000)
  public void aHandlerThatThrowsIsKeptAndTheGraphFinishes() throws InterruptedException {
    AssertionError thrown = new AssertionError("Failed on purpose");
    PartlyRejectingExecutorService service = new PartlyRejectingExecutorService("a", 1, false);
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    graph.addEdge(0, "b", "a");
    List<String> ran = new CopyOnWriteArrayList<>();

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            perNode(node -> () -> ran.add(node)),
            graph,
            null,
            true,
            (worker, cause) -> {
              throw thrown;
            });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(ran).containsExactly("b");
    assertThat(orchestrator.getFailures()).hasSize(2).contains(thrown);
  }

  /**
   * An executor service can run a task inside {@code execute}. Then the callback of the task runs
   * while the scheduling thread holds the lock. The rejected workers of that callback still reach
   * the handler, without the lock, from the outer call.
   */
  @Test(timeOut = 30_000)
  public void rejectionsInsideACallbackThatRunsInExecuteReachTheHandler()
      throws InterruptedException {
    DirectExecutorService service = new DirectExecutorService("b");
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    graph.addNode("c");
    graph.addEdge(0, "b", "a");
    graph.addEdge(0, "c", "b");
    List<String> events = new CopyOnWriteArrayList<>();

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            perNode(node -> () -> events.add("ran " + node)),
            graph,
            null,
            true,
            (worker, cause) -> events.add("not started " + worker.getTasks()));
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(events).containsExactly("ran a", "not started [b]", "ran c");
  }

  /**
   * Many rejected workers, each of its own node, reach the handler one after the other on the
   * scheduling thread. The orchestrator starts no thread of its own for them.
   */
  @Test(timeOut = 30_000)
  public void aLargeBatchOfRejectedWorkersCompletesWithoutExtraThreads()
      throws InterruptedException {
    RejectingExecutorService service = new RejectingExecutorService();
    DynamicGraph<String> graph = new DynamicGraph<>();
    for (int i = 0; i < 2_000; i++) {
      graph.addNode("n" + i);
    }
    for (int i = 1; i < 2_000; i += 2) {
      graph.addEdge(0, "n" + i, "n" + (i - 1));
    }
    Thread caller = Thread.currentThread();
    AtomicInteger handled = new AtomicInteger();
    AtomicInteger otherThreads = new AtomicInteger();
    int threadsBefore = Thread.activeCount();

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            perNode(node -> () -> {}),
            graph,
            null,
            true,
            (worker, cause) -> {
              handled.incrementAndGet();
              if (!Thread.currentThread().equals(caller)) {
                otherThreads.incrementAndGet();
              }
            });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(handled).hasValue(2_000);
    assertThat(otherThreads).hasValue(0);
    assertThat(Thread.activeCount()).isLessThanOrEqualTo(threadsBefore);
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(2_000);
  }

  private static IThreadWorkerFactory<String> perNode(Function<String, Runnable> body) {
    return freeNodes -> {
      List<IWorker<String>> workers = new ArrayList<>();
      for (String node : freeNodes) {
        workers.add(new SampleWorker(List.of(node), body.apply(node)));
      }
      return workers;
    };
  }

  /** Runs each task inside {@code execute}, except the worker of one node, which it rejects. */
  private static class DirectExecutorService extends AbstractExecutorService {

    private final String rejectedNode;
    private boolean shutdown;

    DirectExecutorService(String rejectedNode) {
      this.rejectedNode = rejectedNode;
    }

    @Override
    public void execute(Runnable command) {
      @SuppressWarnings("unchecked")
      List<String> tasks = ((IWorker<String>) command).getTasks();
      if (tasks.contains(rejectedNode)) {
        throw new RejectedExecutionException("rejected on purpose");
      }
      command.run();
    }

    @Override
    public void shutdown() {
      shutdown = true;
    }

    @Override
    public List<Runnable> shutdownNow() {
      shutdown();
      return List.of();
    }

    @Override
    public boolean isShutdown() {
      return shutdown;
    }

    @Override
    public boolean isTerminated() {
      return shutdown;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return shutdown;
    }
  }

  /**
   * Two graphs share one pool, as the {@code <test>} tags of a suite with the global thread pool
   * do. Cancelling one graph interrupts its worker that runs, reports its worker that waits in the
   * queue and its dependent node as not started, and completes that graph. The other graph and the
   * pool keep running.
   */
  @Test(timeOut = 30_000)
  public void cancellingAGraphStopsOnlyItsOwnWorkOnASharedPool() throws InterruptedException {
    ExecutorService shared = Executors.newFixedThreadPool(2);
    try {
      CountDownLatch bothRunning = new CountDownLatch(2);
      CountDownLatch releaseOther = new CountDownLatch(1);
      List<String> events = new CopyOnWriteArrayList<>();

      DynamicGraph<String> cancelledGraph = new DynamicGraph<>();
      cancelledGraph.addNode("running");
      cancelledGraph.addNode("dependent");
      cancelledGraph.addNode("queued");
      cancelledGraph.addEdge(0, "dependent", "running");
      IThreadWorkerFactory<String> cancelledFactory =
          freeNodes -> {
            List<IWorker<String>> workers = new ArrayList<>();
            for (String node : freeNodes) {
              workers.add(
                  new SampleWorker(
                      List.of(node),
                      () -> {
                        if (!node.equals("running")) {
                          events.add("ran " + node);
                          return;
                        }
                        bothRunning.countDown();
                        try {
                          Thread.sleep(20_000);
                          events.add("running was not interrupted");
                        } catch (InterruptedException e) {
                          events.add("running interrupted");
                        }
                      }));
            }
            return workers;
          };
      GraphOrchestrator<String> cancelled =
          new GraphOrchestrator<>(
              shared,
              cancelledFactory,
              cancelledGraph,
              null,
              false,
              (worker, cause) -> events.add("not started " + worker.getTasks()));

      DynamicGraph<String> otherGraph = new DynamicGraph<>();
      otherGraph.addNode("other");
      GraphOrchestrator<String> other =
          new GraphOrchestrator<>(
              shared,
              freeNodes ->
                  List.of(
                      new SampleWorker(
                          freeNodes,
                          () -> {
                            bothRunning.countDown();
                            try {
                              assertThat(releaseOther.await(10, TimeUnit.SECONDS)).isTrue();
                            } catch (InterruptedException e) {
                              Thread.currentThread().interrupt();
                            }
                            events.add("ran other");
                          })),
              otherGraph,
              null,
              false);

      other.run();
      cancelled.run();
      // "running" and "other" use both threads, so "queued" waits in the queue of the pool.
      assertThat(bothRunning.await(10, TimeUnit.SECONDS)).isTrue();

      cancelled.cancel();

      assertThat(cancelled.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
      assertThat(events)
          .containsExactlyInAnyOrder(
              "running interrupted", "not started [queued]", "not started [dependent]");
      assertThat(shared.isShutdown()).isFalse();
      assertThat(other.awaitCompletion(100, TimeUnit.MILLISECONDS)).isFalse();

      releaseOther.countDown();

      assertThat(other.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
      assertThat(events).contains("ran other");
      assertThat(shared.isShutdown()).isFalse();
    } finally {
      shared.shutdownNow();
    }
  }

  /**
   * A worker that the executor service rejected was already reported as not started. Cancelling the
   * graph later must not report it again. The orchestrator keeps only the tasks whose callback has
   * not run, so it does not cancel a rejected task or a task that ended.
   */
  @Test(timeOut = 30_000, description = "GITHUB-3836")
  public void cancellingAGraphDoesNotReportARejectedOrEndedWorkerAgain()
      throws InterruptedException {
    CountDownLatch release = new CountDownLatch(1);
    CountDownLatch cRunning = new CountDownLatch(1);
    PartlyRejectingExecutorService service = new PartlyRejectingExecutorService("a", 2, false);
    DynamicGraph<String> graph = new DynamicGraph<>();
    for (String node : List.of("a", "b", "c")) {
      graph.addNode(node);
    }
    List<String> events = new CopyOnWriteArrayList<>();
    IThreadWorkerFactory<String> factory =
        freeNodes -> {
          List<IWorker<String>> workers = new ArrayList<>();
          for (String node : freeNodes) {
            workers.add(
                new SampleWorker(
                    List.of(node),
                    () -> {
                      if (node.equals("c")) {
                        cRunning.countDown();
                        try {
                          release.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                          events.add("c interrupted");
                        }
                      }
                      events.add("ran " + node);
                    }));
          }
          return workers;
        };
    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            factory,
            graph,
            null,
            true,
            (worker, cause) -> events.add("not started " + worker.getTasks()));
    orchestrator.run();
    assertThat(cRunning.await(10, TimeUnit.SECONDS)).isTrue();
    // Wait until b ended, so that its task is no longer outstanding.
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (!events.contains("ran b") && System.nanoTime() < deadline) {
      Thread.sleep(10);
    }

    orchestrator.cancel();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(events)
        .containsExactlyInAnyOrder("not started [a]", "ran b", "c interrupted", "ran c");
  }

  /**
   * A not-started handler can wait for another worker to stop. It must run outside the orchestrator
   * lock, so that cancel() can still reach the running worker and deliver its interrupt.
   */
  @Test(timeOut = 30_000)
  public void cancellingDoesNotWaitForANotStartedHandlerBeforeInterruptingRunningWorker()
      throws Exception {
    CountDownLatch handlerEntered = new CountDownLatch(1);
    CountDownLatch runningStarted = new CountDownLatch(1);
    CountDownLatch runningInterrupted = new CountDownLatch(1);
    CountDownLatch handlerDone = new CountDownLatch(1);
    PartlyRejectingExecutorService service =
        new PartlyRejectingExecutorService("rejected", 1, false);
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("running");
    graph.addNode("rejected");
    List<String> events = new CopyOnWriteArrayList<>();
    IThreadWorkerFactory<String> factory =
        freeNodes -> {
          List<IWorker<String>> workers = new ArrayList<>();
          for (String node : freeNodes) {
            workers.add(
                new SampleWorker(
                    List.of(node),
                    () -> {
                      if (node.equals("rejected")) {
                        events.add("ran rejected");
                        return;
                      }
                      runningStarted.countDown();
                      try {
                        Thread.sleep(20_000);
                        events.add("running was not interrupted");
                      } catch (InterruptedException e) {
                        runningInterrupted.countDown();
                        events.add("running interrupted");
                      }
                    }));
          }
          return workers;
        };
    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            factory,
            graph,
            null,
            true,
            (worker, cause) -> {
              events.add("not started " + worker.getTasks());
              handlerEntered.countDown();
              try {
                assertThat(runningInterrupted.await(10, TimeUnit.SECONDS)).isTrue();
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              } finally {
                handlerDone.countDown();
              }
            });
    Thread runner = new Thread(orchestrator::run, "cancel-handler-runner");
    runner.start();
    try {
      assertThat(handlerEntered.await(10, TimeUnit.SECONDS)).isTrue();
      assertThat(runningStarted.await(10, TimeUnit.SECONDS)).isTrue();

      orchestrator.cancel();

      assertThat(runningInterrupted.await(10, TimeUnit.SECONDS)).isTrue();
      assertThat(handlerDone.await(10, TimeUnit.SECONDS)).isTrue();
      runner.join(10_000);
      assertThat(runner.isAlive()).isFalse();
      assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
      assertThat(events).containsExactlyInAnyOrder("not started [rejected]", "running interrupted");
    } finally {
      service.shutdownNow();
      runner.join(5_000);
    }
  }

  /**
   * An AssertionError from the not-started handler is kept with the failures, but the nodes still
   * become finished and the graph completes.
   */
  @Test(timeOut = 30_000)
  public void aNotStartedHandlerThatThrowsAnAssertionErrorDoesNotStrandTheGraph()
      throws InterruptedException {
    RejectingExecutorService service = new RejectingExecutorService();
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    graph.addEdge(0, "b", "a");
    AtomicBoolean thrown = new AtomicBoolean();
    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            freeNodes -> List.of(new SampleWorker(freeNodes, () -> {})),
            graph,
            null,
            true,
            (worker, cause) -> {
              if (thrown.compareAndSet(false, true)) {
                throw new AssertionError("handler failed on purpose");
              }
            });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(2);
    assertThat(service.shutdowns()).isEqualTo(1);
    assertThat(orchestrator.getFailures())
        .filteredOn(AssertionError.class::isInstance)
        .hasSize(1)
        .allSatisfy(failure -> assertThat(failure).hasMessage("handler failed on purpose"));
    assertThat(orchestrator.getFailures())
        .filteredOn(RejectedExecutionException.class::isInstance)
        .hasSize(2);
  }

  /**
   * Runs each task on a pool, except the worker of one node. It rejects that worker, or cancels its
   * task before the worker starts.
   */
  private static class PartlyRejectingExecutorService extends AbstractExecutorService {

    private final String rejectedNode;
    private final boolean cancelInsteadOfReject;
    private final ExecutorService delegate;
    private final Map<String, AtomicInteger> submissions = new ConcurrentHashMap<>();
    private final AtomicInteger shutdowns = new AtomicInteger();

    PartlyRejectingExecutorService(
        String rejectedNode, int threads, boolean cancelInsteadOfReject) {
      this.rejectedNode = rejectedNode;
      this.cancelInsteadOfReject = cancelInsteadOfReject;
      this.delegate = Executors.newFixedThreadPool(threads);
    }

    Map<String, AtomicInteger> submissions() {
      return submissions;
    }

    int shutdowns() {
      return shutdowns.get();
    }

    @Override
    public void execute(Runnable command) {
      @SuppressWarnings("unchecked")
      List<String> tasks = ((IWorker<String>) command).getTasks();
      for (String task : tasks) {
        submissions.computeIfAbsent(task, key -> new AtomicInteger()).incrementAndGet();
      }
      if (tasks.contains(rejectedNode)) {
        if (cancelInsteadOfReject) {
          // Accept the task, then cancel it before a thread runs it.
          ((Future<?>) command).cancel(false);
          return;
        }
        throw new RejectedExecutionException("rejected on purpose");
      }
      delegate.execute(command);
    }

    @Override
    public void shutdown() {
      shutdowns.incrementAndGet();
      delegate.shutdown();
    }

    @Override
    public List<Runnable> shutdownNow() {
      return delegate.shutdownNow();
    }

    @Override
    public boolean isShutdown() {
      return delegate.isShutdown();
    }

    @Override
    public boolean isTerminated() {
      return delegate.isTerminated();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
      return delegate.awaitTermination(timeout, unit);
    }
  }

  private static class RejectOnceExecutorService extends AbstractExecutorService {

    private final ExecutorService delegate = Executors.newSingleThreadExecutor();
    private final AtomicInteger executions = new AtomicInteger();

    int executions() {
      return executions.get();
    }

    @Override
    public void execute(Runnable command) {
      if (executions.incrementAndGet() == 1) {
        throw new RejectedExecutionException("rejected on purpose");
      }
      delegate.execute(command);
    }

    @Override
    public void shutdown() {
      delegate.shutdown();
    }

    @Override
    public List<Runnable> shutdownNow() {
      return delegate.shutdownNow();
    }

    @Override
    public boolean isShutdown() {
      return delegate.isShutdown();
    }

    @Override
    public boolean isTerminated() {
      return delegate.isTerminated();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
      return delegate.awaitTermination(timeout, unit);
    }
  }

  private static class RejectingExecutorService extends AbstractExecutorService {

    private final AtomicInteger executions = new AtomicInteger();
    private final AtomicInteger shutdowns = new AtomicInteger();

    int executions() {
      return executions.get();
    }

    int shutdowns() {
      return shutdowns.get();
    }

    @Override
    public void execute(Runnable command) {
      executions.incrementAndGet();
      throw new RejectedExecutionException("rejected on purpose");
    }

    @Override
    public void shutdown() {
      shutdowns.incrementAndGet();
    }

    @Override
    public List<Runnable> shutdownNow() {
      shutdown();
      return List.of();
    }

    @Override
    public boolean isShutdown() {
      return shutdowns.get() > 0;
    }

    @Override
    public boolean isTerminated() {
      return isShutdown();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return isTerminated();
    }
  }

  private static class AffinityWorker implements IWorker<String> {

    private final List<String> tasks;
    private final List<String> ran;
    private long currentThreadId;
    private long threadIdToRunOn = -1;
    private boolean completed = true;

    AffinityWorker(List<String> tasks, List<String> ran) {
      this.tasks = tasks;
      this.ran = ran;
    }

    @Override
    public void run() {
      currentThreadId = Thread.currentThread().getId();
      if (RuntimeBehavior.enforceThreadAffinity()
          && threadIdToRunOn != -1
          && currentThreadId != threadIdToRunOn) {
        completed = false;
        return;
      }
      ran.addAll(tasks);
    }

    @Override
    public List<String> getTasks() {
      return tasks;
    }

    @Override
    public long getTimeOut() {
      return 0;
    }

    @Override
    public int getPriority() {
      return 0;
    }

    @Override
    public int compareTo(IWorker<String> other) {
      return 0;
    }

    @Override
    public long getCurrentThreadId() {
      return currentThreadId;
    }

    @Override
    public void setThreadIdToRunOn(long threadIdToRunOn) {
      this.threadIdToRunOn = threadIdToRunOn;
    }

    @Override
    public boolean completed() {
      return completed;
    }

    @Override
    public String toString() {
      return tasks.toString();
    }
  }

  private static class SampleWorker implements IWorker<String> {

    private final List<String> tasks;
    private final Runnable body;

    SampleWorker(List<String> tasks, Runnable body) {
      this.tasks = tasks;
      this.body = body;
    }

    @Override
    public void run() {
      body.run();
    }

    @Override
    public List<String> getTasks() {
      return tasks;
    }

    @Override
    public long getTimeOut() {
      return 0;
    }

    @Override
    public int getPriority() {
      return 0;
    }

    @Override
    public int compareTo(IWorker<String> other) {
      return 0;
    }
  }
}
