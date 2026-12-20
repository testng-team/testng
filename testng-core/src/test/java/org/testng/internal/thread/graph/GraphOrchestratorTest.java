package org.testng.internal.thread.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IDynamicGraph;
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
  @Test(timeOut = 30_000)
  public void aRejectionAmongRunningWorkersSchedulesEachNodeOnceAndCompletesOnce()
      throws InterruptedException {
    CountDownLatch rejectionSeen = new CountDownLatch(1);
    PartlyRejectingExecutorService service = new PartlyRejectingExecutorService("b", 3);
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
              return null;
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
        .isInstanceOf(RejectedExecutionException.class);
    assertThat(service.shutdowns()).isEqualTo(1);
    assertThat(graph.getNodeCountWithStatus(IDynamicGraph.Status.FINISHED)).isEqualTo(5);
  }

  /**
   * The follow-up task of a rejected worker runs without the lock of the orchestrator. So it can
   * wait for a worker that is submitted after the rejection. The graph finishes only after the
   * follow-up task ends.
   */
  @Test(timeOut = 30_000)
  public void aFollowUpCanWaitForALaterWorkerAndTheGraphWaitsForIt() throws InterruptedException {
    CountDownLatch laterRan = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    List<String> events = new CopyOnWriteArrayList<>();
    PartlyRejectingExecutorService service = new PartlyRejectingExecutorService("a", 2);
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    IThreadWorkerFactory<String> factory =
        freeNodes -> {
          List<IWorker<String>> workers = new ArrayList<>();
          for (String node : freeNodes) {
            workers.add(
                new SampleWorker(
                    List.of(node),
                    () -> {
                      events.add("ran " + node);
                      laterRan.countDown();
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
            (worker, cause) ->
                () -> {
                  try {
                    if (laterRan.await(10, TimeUnit.SECONDS)) {
                      events.add("follow-up saw b");
                    }
                    if (release.await(10, TimeUnit.SECONDS)) {
                      events.add("follow-up done");
                    }
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                  }
                });
    orchestrator.run();

    assertThat(laterRan.await(10, TimeUnit.SECONDS))
        .withFailMessage("the worker submitted after the rejection must run")
        .isTrue();
    assertThat(orchestrator.awaitCompletion(200, TimeUnit.MILLISECONDS))
        .withFailMessage("the graph must wait for the follow-up task")
        .isFalse();
    release.countDown();
    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(events).containsExactly("ran b", "follow-up saw b", "follow-up done");
    assertThat(orchestrator.getFailures())
        .singleElement()
        .isInstanceOf(RejectedExecutionException.class);
    assertThat(service.shutdowns()).isEqualTo(1);
  }

  /**
   * The follow-up tasks of two rejected workers run at the same time. So the task of the first
   * worker can wait for the task of the second, as when it waits for the lock of its instance.
   */
  @Test(timeOut = 30_000)
  public void theFollowUpsOfTwoRejectedWorkersDoNotWaitForEachOther() throws InterruptedException {
    CountDownLatch secondRan = new CountDownLatch(1);
    List<String> events = new CopyOnWriteArrayList<>();
    RejectingExecutorService service = new RejectingExecutorService();
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");
    IThreadWorkerFactory<String> factory =
        freeNodes -> {
          List<IWorker<String>> workers = new ArrayList<>();
          for (String node : freeNodes) {
            workers.add(new SampleWorker(List.of(node), () -> {}));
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
            (worker, cause) ->
                () -> {
                  String node = worker.getTasks().get(0);
                  if ("b".equals(node)) {
                    events.add("b");
                    secondRan.countDown();
                    return;
                  }
                  try {
                    events.add(secondRan.await(10, TimeUnit.SECONDS) ? "a saw b" : "a waited");
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                  }
                });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(20, TimeUnit.SECONDS)).isTrue();
    assertThat(events).containsExactly("b", "a saw b");
  }

  /** A follow-up task that throws does not stop the graph, and its exception is kept. */
  @Test(timeOut = 30_000)
  public void aFollowUpThatThrowsIsKeptAndTheGraphFinishes() throws InterruptedException {
    AssertionError thrown = new AssertionError("Failed on purpose");
    PartlyRejectingExecutorService service = new PartlyRejectingExecutorService("a", 1);
    DynamicGraph<String> graph = new DynamicGraph<>();
    graph.addNode("a");
    graph.addNode("b");

    GraphOrchestrator<String> orchestrator =
        new GraphOrchestrator<>(
            service,
            freeNodes -> {
              List<IWorker<String>> workers = new ArrayList<>();
              for (String node : freeNodes) {
                workers.add(new SampleWorker(List.of(node), () -> {}));
              }
              return workers;
            },
            graph,
            null,
            true,
            (worker, cause) ->
                () -> {
                  throw thrown;
                });
    orchestrator.run();

    assertThat(orchestrator.awaitCompletion(10, TimeUnit.SECONDS)).isTrue();
    assertThat(orchestrator.getFailures()).hasSize(2).contains(thrown);
  }

  /** Runs each task on a pool, except the worker of one node, which it rejects. */
  private static class PartlyRejectingExecutorService extends AbstractExecutorService {

    private final String rejectedNode;
    private final ExecutorService delegate;
    private final Map<String, AtomicInteger> submissions = new ConcurrentHashMap<>();
    private final AtomicInteger shutdowns = new AtomicInteger();

    PartlyRejectingExecutorService(String rejectedNode, int threads) {
      this.rejectedNode = rejectedNode;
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
