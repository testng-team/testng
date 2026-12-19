package org.testng.concurrency.rejected;

import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IExecutorServiceFactory;
import org.testng.ISuite;
import org.testng.ITestNGMethod;
import org.testng.thread.IWorker;

/**
 * Creates pools that reject the worker of each test method with a given name, or that cancel its
 * task before the worker starts. The pools run every other task, such as the workers of the other
 * test methods.
 */
class RejectingExecutorServiceFactory implements IExecutorServiceFactory {

  private final String rejectedName;
  private final boolean cancelInsteadOfReject;
  private final AtomicInteger rejections = new AtomicInteger();

  RejectingExecutorServiceFactory(String rejectedName, boolean cancelInsteadOfReject) {
    this.rejectedName = rejectedName;
    this.cancelInsteadOfReject = cancelInsteadOfReject;
  }

  int rejections() {
    return rejections.get();
  }

  @Override
  public ExecutorService create(
      int corePoolSize,
      int maximumPoolSize,
      long keepAliveTime,
      TimeUnit unit,
      BlockingQueue<Runnable> workQueue,
      ThreadFactory threadFactory) {
    return new Rejecting(
        new ThreadPoolExecutor(
            corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue, threadFactory));
  }

  @Override
  public ExecutorService createGlobalThreadPool(int parallelism, String threadNamePrefix) {
    return new Rejecting(
        IExecutorServiceFactory.super.createGlobalThreadPool(parallelism, threadNamePrefix));
  }

  private class Rejecting extends AbstractExecutorService {

    private final ExecutorService delegate;

    Rejecting(ExecutorService delegate) {
      this.delegate = delegate;
    }

    @Override
    public void execute(Runnable command) {
      if (command instanceof IWorker && runsTheRejectedMethod((IWorker<?>) command)) {
        rejections.incrementAndGet();
        if (cancelInsteadOfReject && command instanceof Future) {
          // Accept the task, then cancel it before a thread runs it.
          ((Future<?>) command).cancel(false);
          return;
        }
        throw new RejectedExecutionException("rejected on purpose: " + rejectedName);
      }
      delegate.execute(command);
    }

    private boolean runsTheRejectedMethod(IWorker<?> worker) {
      return worker.getTasks().stream()
          .anyMatch(
              task ->
                  (task instanceof ITestNGMethod
                          && ((ITestNGMethod) task).getMethodName().equals(rejectedName))
                      || (task instanceof ISuite
                          && ((ISuite) task).getName().equals(rejectedName)));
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
}
