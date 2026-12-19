package org.testng.internal.thread.graph;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BiConsumer;
import org.jspecify.annotations.Nullable;
import org.testng.thread.IWorker;

/**
 * Runs a worker, and then passes the worker and an exception, if any, to a callback. The exception
 * is the one that {@link FutureTask#get()} throws, which wraps what the worker threw. When the task
 * is cancelled, it does not call the callback (GITHUB-3842).
 *
 * <p>The task is also a worker. It passes {@code getTasks}, {@code getTimeOut}, {@code getPriority}
 * and {@code compareTo} on to the worker that it runs.
 *
 * @param <T> the type of the graph nodes.
 */
public class TestNGFutureTask<T> extends FutureTask<IWorker<T>> implements IWorker<T> {

  private final IWorker<T> worker;
  private final BiConsumer<IWorker<T>, @Nullable Throwable> callback;

  /**
   * Creates the task.
   *
   * @param worker the worker to run.
   * @param callback gets the worker when the task ends. It also gets the exception, or {@code null}
   *     when there is none. See the class javadoc.
   */
  public TestNGFutureTask(IWorker<T> worker, BiConsumer<IWorker<T>, @Nullable Throwable> callback) {
    super(worker, worker);
    this.callback = callback;
    this.worker = worker;
  }

  @Override
  public void run() {
    super.run();
  }

  @Override
  protected void done() {
    @Nullable Throwable throwable = null;
    try {
      // Call get() only to find out whether the task ended with an exception. The result is
      // always the worker itself, because of super(worker, worker) above. The worker must reach
      // the callback when the task ends, with or without an exception. Otherwise the orchestrator
      // never learns which graph nodes finished. See GITHUB-3238. A cancelled task is different.
      // Then get() throws CancellationException, which this method does not catch. So the
      // callback does not run (GITHUB-3842).
      super.get();
    } catch (CancellationException | InterruptedException | ExecutionException e) {
      throwable = e;
    }
    callback.accept(worker, throwable);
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
}
