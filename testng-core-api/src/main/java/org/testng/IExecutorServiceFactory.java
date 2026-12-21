package org.testng;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates the thread pools that TestNG runs its work in.
 *
 * <p>Set it with {@code TestNG.setExecutorServiceFactory} or with {@code -threadpoolfactoryclass}.
 * The default calls the constructor of {@link java.util.concurrent.ThreadPoolExecutor}.
 */
@FunctionalInterface
public interface IExecutorServiceFactory {

  /**
   * Creates a thread pool. The parameters are those of the constructor of {@link
   * java.util.concurrent.ThreadPoolExecutor}.
   *
   * @param corePoolSize the number of threads that the pool keeps, also when they have no work.
   * @param maximumPoolSize the highest number of threads in the pool.
   * @param keepAliveTime how long a thread above {@code corePoolSize} waits for work before it
   *     stops.
   * @param unit the unit of {@code keepAliveTime}.
   * @param workQueue the queue that holds the tasks before they run.
   * @param threadFactory the factory that creates the threads.
   * @return the thread pool.
   */
  ExecutorService create(
      int corePoolSize,
      int maximumPoolSize,
      long keepAliveTime,
      TimeUnit unit,
      BlockingQueue<Runnable> workQueue,
      ThreadFactory threadFactory);

  /**
   * Creates the one thread pool of a suite whose {@code use-global-thread-pool} is true. The test
   * methods and the rows of their parallel data providers all run in this pool.
   *
   * <p><strong>Important:</strong> return a {@link ForkJoinPool}, as the default does. A test
   * method with a data provider puts the tasks for its rows into this same pool, and then waits for
   * them. In a {@link ForkJoinPool}, the waiting thread runs those tasks itself. Another pool, for
   * example a {@link java.util.concurrent.ThreadPoolExecutor}, can run fewer tasks at a time than
   * it should, or stop in a deadlock. See GITHUB-3242. Use such a pool only when it has enough
   * threads for all the waiting tasks.
   *
   * @param parallelism the number of threads to use, from {@code thread-count}.
   * @param threadNamePrefix the start of the name of each thread. The default names each thread
   *     {@code threadNamePrefix-N}.
   * @return the thread pool of the suite.
   */
  default ExecutorService createGlobalThreadPool(int parallelism, String threadNamePrefix) {
    AtomicInteger threadNumber = new AtomicInteger(1);
    ForkJoinPool.ForkJoinWorkerThreadFactory threadFactory =
        pool -> {
          ForkJoinWorkerThread thread =
              ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
          thread.setName(threadNamePrefix + "-" + threadNumber.getAndIncrement());
          return thread;
        };
    return new ForkJoinPool(Math.max(parallelism, 1), threadFactory, null, /* asyncMode= */ true);
  }
}
