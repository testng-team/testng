package org.testng.concurrency.rejected;

import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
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
 * Creates pools that reject the worker of each test method or suite with one of the given names.
 * The pools run every other task, such as the workers of the other test methods.
 */
class RejectingExecutorServiceFactory implements IExecutorServiceFactory {

  private final Set<String> rejectedNames;
  private final Runnable beforeRejection;
  private final int acceptedFirst;
  private final AtomicInteger matches = new AtomicInteger();
  private final AtomicInteger rejections = new AtomicInteger();

  RejectingExecutorServiceFactory(String... rejectedNames) {
    this(() -> {}, rejectedNames);
  }

  /**
   * @param beforeRejection runs on the submitting thread before each rejection, for example to wait
   *     until a worker that was accepted before is in a given state.
   */
  RejectingExecutorServiceFactory(Runnable beforeRejection, String... rejectedNames) {
    this(0, beforeRejection, rejectedNames);
  }

  private RejectingExecutorServiceFactory(
      int acceptedFirst, Runnable beforeRejection, String... rejectedNames) {
    this.rejectedNames = Set.of(rejectedNames);
    this.beforeRejection = beforeRejection;
    this.acceptedFirst = acceptedFirst;
  }

  /**
   * Accepts the first worker of a method with one of the names, for example the worker of one
   * {@code @Factory} instance, and rejects the next ones.
   */
  static RejectingExecutorServiceFactory afterTheFirst(String... rejectedNames) {
    return afterTheFirst(() -> {}, rejectedNames);
  }

  /**
   * As {@link #afterTheFirst(String...)}, and runs {@code beforeRejection} before each rejection.
   */
  static RejectingExecutorServiceFactory afterTheFirst(
      Runnable beforeRejection, String... rejectedNames) {
    return new RejectingExecutorServiceFactory(1, beforeRejection, rejectedNames);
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
      if (command instanceof IWorker
          && runsTheRejectedMethod((IWorker<?>) command)
          && matches.incrementAndGet() > acceptedFirst) {
        rejections.incrementAndGet();
        beforeRejection.run();
        throw new RejectedExecutionException("rejected on purpose: " + rejectedNames);
      }
      delegate.execute(command);
    }

    private boolean runsTheRejectedMethod(IWorker<?> worker) {
      return worker.getTasks().stream()
          .anyMatch(
              task ->
                  (task instanceof ITestNGMethod
                          && rejectedNames.contains(((ITestNGMethod) task).getMethodName()))
                      || (task instanceof ISuite
                          && rejectedNames.contains(((ISuite) task).getName())));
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
