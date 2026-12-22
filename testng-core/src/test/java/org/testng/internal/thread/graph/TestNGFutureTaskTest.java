package org.testng.internal.thread.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.thread.IWorker;

public class TestNGFutureTaskTest {

  @Test(description = "GITHUB-3238")
  public void ensureCallbackReceivesTheWorkerWhenItCompletesExceptionally() {
    RuntimeException failure = new RuntimeException("Failed on purpose");
    IWorker<String> worker =
        new SampleWorker(
            () -> {
              throw failure;
            });
    RecordingCallback callback = new RecordingCallback();

    new TestNGFutureTask<>(worker, callback).run();

    assertThat(callback.reported)
        .withFailMessage(
            "the orchestrator cannot update the graph unless it is told which worker finished")
        .isSameAs(worker);
    assertThat(callback.error)
        .withFailMessage("the failure that ended the worker must not be discarded")
        .isInstanceOf(ExecutionException.class)
        .hasCause(failure);
  }

  @Test(description = "GITHUB-3238")
  public void ensureCallbackReceivesTheWorkerWhenItCompletesNormally() {
    IWorker<String> worker = new SampleWorker(() -> {});
    RecordingCallback callback = new RecordingCallback();

    new TestNGFutureTask<>(worker, callback).run();

    assertThat(callback.reported).isSameAs(worker);
    assertThat(callback.error).isNull();
  }

  @Test(description = "GITHUB-3842")
  public void ensureCancellingTheTaskBeforeItStartsReportsTheWorkerAsNotStarted() {
    AtomicInteger runs = new AtomicInteger();
    IWorker<String> worker = new SampleWorker(runs::incrementAndGet);
    RecordingCallback callback = new RecordingCallback();
    TestNGFutureTask<String> task = new TestNGFutureTask<>(worker, callback);

    assertThat(task.cancel(false))
        .withFailMessage("cancel() must not throw for a task that has not run yet")
        .isTrue();
    task.run();

    assertThat(callback.reported)
        .withFailMessage(
            "the orchestrator cannot finish the graph unless a cancelled worker is reported")
        .isSameAs(worker);
    assertThat(callback.error).isInstanceOf(TestNGFutureTask.CancelledBeforeStartException.class);
    assertThat(callback.calls.get()).isEqualTo(1);
    assertThat(runs.get())
        .withFailMessage("a worker reported as not started must not run")
        .isZero();
  }

  @Test(description = "GITHUB-3842", timeOut = 10_000, dataProvider = "mayInterrupt")
  public void ensureCancellingTheTaskWhileItRunsReportsTheWorkerWhenItReturns(
      boolean mayInterruptIfRunning) throws InterruptedException {
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicBoolean interrupted = new AtomicBoolean();
    IWorker<String> worker =
        new SampleWorker(
            () -> {
              started.countDown();
              // Ignore the interruption, as a test method that does not check for it.
              boolean released = false;
              while (!released) {
                try {
                  release.await();
                  released = true;
                } catch (InterruptedException e) {
                  interrupted.set(true);
                }
              }
              // await() returns normally when the latch opens just after the interruption, and then
              // leaves the flag set. The interruption comes before cancel() returns, so before
              // the latch opens.
              if (Thread.interrupted()) {
                interrupted.set(true);
              }
            });
    RecordingCallback callback = new RecordingCallback();
    TestNGFutureTask<String> task = new TestNGFutureTask<>(worker, callback);
    Thread runner = new Thread(task);
    runner.start();
    try {
      assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

      assertThat(task.cancel(mayInterruptIfRunning)).isTrue();
      assertThat(callback.calls.get())
          .withFailMessage("the worker still runs, so its nodes must not be finished yet")
          .isZero();
    } finally {
      // Release the runner even when an assertion above fails, so that it does not stay blocked.
      release.countDown();
      runner.join(5_000);
    }

    assertThat(runner.isAlive()).isFalse();
    assertThat(callback.calls.get()).isEqualTo(1);
    assertThat(callback.reported).isSameAs(worker);
    assertThat(callback.error)
        .isInstanceOf(CancellationException.class)
        .isNotInstanceOf(TestNGFutureTask.CancelledBeforeStartException.class);
    assertThat(interrupted.get()).isEqualTo(mayInterruptIfRunning);
  }

  @DataProvider
  public Object[][] mayInterrupt() {
    return new Object[][] {{false}, {true}};
  }

  @Test(description = "GITHUB-3842")
  public void ensureCancellingATaskThatEndedDoesNotReportTheWorkerAgain() {
    IWorker<String> worker = new SampleWorker(() -> {});
    RecordingCallback callback = new RecordingCallback();
    TestNGFutureTask<String> task = new TestNGFutureTask<>(worker, callback);

    task.run();

    assertThat(task.cancel(false)).isFalse();
    assertThat(callback.calls.get()).isEqualTo(1);
    assertThat(callback.error).isNull();
  }

  /**
   * A graph that is cancelled after it queued a task must not start the worker of that task when a
   * thread takes it. The task then reports the worker as not started.
   */
  @Test(description = "GITHUB-3836")
  public void ensureATaskThatMayNoLongerStartReportsTheWorkerAsNotStarted() {
    AtomicInteger runs = new AtomicInteger();
    IWorker<String> worker = new SampleWorker(runs::incrementAndGet);
    RecordingCallback callback = new RecordingCallback();
    TestNGFutureTask<String> task = new TestNGFutureTask<>(worker, callback, () -> false);

    task.run();

    assertThat(runs.get()).isZero();
    assertThat(task.isCancelled()).isTrue();
    assertThat(callback.calls.get()).isEqualTo(1);
    assertThat(callback.reported).isSameAs(worker);
    assertThat(callback.error).isInstanceOf(TestNGFutureTask.CancelledBeforeStartException.class);
  }

  /** Records what the callback gets. The callback can run on another thread. */
  private static class RecordingCallback
      implements BiConsumer<IWorker<String>, @Nullable Throwable> {

    // Both stay null until the callback fires, and error stays null on a clean completion.
    private volatile @Nullable IWorker<String> reported;
    private volatile @Nullable Throwable error;
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public void accept(IWorker<String> worker, @Nullable Throwable throwable) {
      calls.incrementAndGet();
      this.reported = worker;
      this.error = throwable;
    }
  }

  private static class SampleWorker implements IWorker<String> {

    private final Runnable body;

    SampleWorker(Runnable body) {
      this.body = body;
    }

    @Override
    public void run() {
      body.run();
    }

    @Override
    public List<String> getTasks() {
      return List.of("task");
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
