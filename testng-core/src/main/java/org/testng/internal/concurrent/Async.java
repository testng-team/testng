package org.testng.internal.concurrent;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import org.testng.ITestResult;
import org.testng.internal.invokers.TestMethodWithDataProviderMethodWorker;

/** Runs the workers of data provider rows on an executor, and returns their results as futures. */
public final class Async {

  private Async() {
    // No instances.
  }

  /**
   * Runs a worker on an executor service.
   *
   * @param worker the worker of one data provider row.
   * @param service the executor service that runs the worker.
   * @return a future that completes with the results of the worker, or with the exception that it
   *     throws, when the executor runs the task.
   */
  public static CompletableFuture<List<ITestResult>> run(
      TestMethodWithDataProviderMethodWorker worker, ExecutorService service) {
    AsyncTask asyncTask = new AsyncTask(worker);
    service.execute(asyncTask);
    return asyncTask.result;
  }

  private static class AsyncTask implements Runnable, Comparable<AsyncTask> {
    private final CompletableFuture<List<ITestResult>> result = new CompletableFuture<>();
    private final TestMethodWithDataProviderMethodWorker worker;

    public AsyncTask(TestMethodWithDataProviderMethodWorker worker) {
      this.worker = worker;
    }

    @Override
    public void run() {
      try {
        if (!result.isDone()) {
          result.complete(worker.call());
        }
      } catch (Throwable t) {
        result.completeExceptionally(t);
      }
    }

    @Override
    public int compareTo(AsyncTask o) {
      return worker.compareTo(o.worker);
    }
  }
}
