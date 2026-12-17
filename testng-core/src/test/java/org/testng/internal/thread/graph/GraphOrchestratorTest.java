package org.testng.internal.thread.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CopyOnWriteArrayList;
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
