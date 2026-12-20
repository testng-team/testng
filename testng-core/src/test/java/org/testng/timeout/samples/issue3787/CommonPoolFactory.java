package org.testng.timeout.samples.issue3787;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import org.testng.IExecutorServiceFactory;

/** Gives {@link ForkJoinPool#commonPool()}, which ignores {@code shutdown()} and never ends. */
public class CommonPoolFactory implements IExecutorServiceFactory {

  @Override
  public ExecutorService create(
      int corePoolSize,
      int maximumPoolSize,
      long keepAliveTime,
      TimeUnit unit,
      BlockingQueue<Runnable> workQueue,
      ThreadFactory threadFactory) {
    return ForkJoinPool.commonPool();
  }
}
