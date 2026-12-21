package org.testng.internal.thread.graph;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;
import org.testng.thread.IWorker;

/**
 * Runs a worker, and then passes the worker and an exception, if any, to a callback. The task calls
 * the callback once, when the worker can no longer run:
 *
 * <ul>
 *   <li>When the worker ends, the exception is the one that {@link FutureTask#get()} throws, which
 *       wraps what the worker threw. It is {@code null} when the worker ended normally.
 *   <li>When the task is cancelled before the worker starts, the worker never runs. The exception
 *       is a {@link CancelledBeforeStartException}, and the task calls the callback at once.
 *   <li>When the task is cancelled while the worker runs, the task calls the callback when the
 *       worker returns, with a {@link CancellationException}. So the results of the worker exist
 *       when the callback runs. See GITHUB-3842.
 * </ul>
 *
 * <p>The task is also a worker. It passes {@code getTasks}, {@code getTimeOut}, {@code getPriority}
 * and {@code compareTo} on to the worker that it runs.
 *
 * @param <T> the type of the graph nodes.
 */
public class TestNGFutureTask<T> extends FutureTask<IWorker<T>> implements IWorker<T> {

  private static final int NOT_STARTED = 0;
  private static final int RUNNING = 1;
  private static final int ENDED = 2;
  private static final int ABANDONED = 3;

  private final IWorker<T> worker;
  private final BiConsumer<IWorker<T>, @Nullable Throwable> callback;
  // Only one of the worker thread and cancel() can move the task out of NOT_STARTED. So a worker
  // either runs or is reported as not started, never both.
  private final AtomicInteger state;
  private final AtomicBoolean reported = new AtomicBoolean();

  /**
   * Creates the task.
   *
   * @param worker the worker to run.
   * @param callback gets the worker once, when the worker can no longer run. It also gets the
   *     exception, or {@code null} when there is none. See the class javadoc.
   */
  public TestNGFutureTask(IWorker<T> worker, BiConsumer<IWorker<T>, @Nullable Throwable> callback) {
    this(worker, callback, () -> true);
  }

  /**
   * Creates a task whose worker starts only if {@code mayStart} still allows it when a thread takes
   * the task. Otherwise the task cancels itself, and the callback gets a {@link
   * CancelledBeforeStartException}, as when the task is cancelled before the worker starts.
   *
   * @param worker the worker to run.
   * @param callback gets the worker once, when the worker can no longer run. See the class javadoc.
   * @param mayStart tells, on the thread that takes the task, whether the worker can start.
   */
  public TestNGFutureTask(
      IWorker<T> worker,
      BiConsumer<IWorker<T>, @Nullable Throwable> callback,
      BooleanSupplier mayStart) {
    this(worker, callback, mayStart, new AtomicInteger(NOT_STARTED), new AtomicReference<>());
  }

  private TestNGFutureTask(
      IWorker<T> worker,
      BiConsumer<IWorker<T>, @Nullable Throwable> callback,
      BooleanSupplier mayStart,
      AtomicInteger state,
      AtomicReference<@Nullable TestNGFutureTask<T>> self) {
    super(() -> runWorker(worker, mayStart, state, self), worker);
    this.callback = callback;
    this.worker = worker;
    this.state = state;
    self.set(this);
  }

  private static <T> void runWorker(
      IWorker<T> worker,
      BooleanSupplier mayStart,
      AtomicInteger state,
      AtomicReference<@Nullable TestNGFutureTask<T>> self) {
    if (!mayStart.getAsBoolean()) {
      TestNGFutureTask<T> task = self.get();
      if (task != null) {
        // done() then reports the worker as not started, and the check below stops it.
        task.cancel(false);
      }
    }
    if (!state.compareAndSet(NOT_STARTED, RUNNING)) {
      // cancel() reported the worker as not started. Do not run it.
      return;
    }
    try {
      worker.run();
    } finally {
      state.set(ENDED);
      TestNGFutureTask<T> task = self.get();
      if (task != null && task.isCancelled()) {
        // done() ran while the worker ran, and left the report to this thread.
        task.report(new CancellationException("The task was cancelled while its worker ran"));
      }
    }
  }

  @Override
  public void run() {
    super.run();
  }

  @Override
  protected void done() {
    if (isCancelled()) {
      if (state.compareAndSet(NOT_STARTED, ABANDONED)) {
        report(new CancelledBeforeStartException());
      } else if (state.get() == ENDED) {
        report(new CancellationException("The task was cancelled after its worker ended"));
      }
      // Otherwise the worker still runs, and runWorker reports it when it returns.
      return;
    }
    @Nullable Throwable throwable = null;
    try {
      // Call get() only to find out whether the task ended with an exception. The result is
      // always the worker itself, because of super(..., worker) above. The worker must reach the
      // callback when the task ends, with or without an exception. Otherwise the orchestrator
      // never learns which graph nodes finished. See GITHUB-3238.
      super.get();
    } catch (InterruptedException | ExecutionException e) {
      throwable = e;
    }
    report(throwable);
  }

  private void report(@Nullable Throwable throwable) {
    if (reported.compareAndSet(false, true)) {
      callback.accept(worker, throwable);
    }
  }

  @Override
  public List<T> getTasks() {
    return worker.getTasks();
  }

  @Override
  public long getTimeOut() {
    return worker.getTimeOut();
  }

  @Override
  public int getPriority() {
    return worker.getPriority();
  }

  @Override
  public int compareTo(IWorker<T> o) {
    return this.worker.compareTo(o);
  }

  /**
   * Tells the callback of a {@link TestNGFutureTask} that the task was cancelled before its worker
   * started, so the worker never runs.
   */
  public static final class CancelledBeforeStartException extends CancellationException {

    private static final long serialVersionUID = 1L;

    CancelledBeforeStartException() {
      super("The task was cancelled before its worker started");
    }
  }
}
