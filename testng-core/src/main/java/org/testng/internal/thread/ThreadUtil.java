package org.testng.internal.thread;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.internal.IConfiguration;
import org.testng.internal.Utils;
import org.testng.log4testng.Logger;

/** Helper methods for the threads and the executors of TestNG. */
public class ThreadUtil {

  /** The start of the name of each thread that {@link TestNGThreadFactory} creates. */
  public static final String THREAD_NAME = "TestNG";

  // A timed invocation can get an executor of its own. An invocation that ignores its time-out
  // keeps running next to the one after it. The thread factories of these executors share one
  // counter. So with the default executor service factory, no two of their threads get the same
  // name. See GITHUB-2091.
  private static final AtomicInteger TIMED_INVOCATION_THREAD_NUMBER = new AtomicInteger(1);

  /**
   * Returns whether the current thread is a TestNG thread. It only checks whether the thread name
   * contains {@code TestNG}. So another thread with such a name counts too.
   *
   * @return {@code true} when the name of the current thread contains {@code TestNG}.
   */
  public static boolean isTestNGThread() {
    return Thread.currentThread().getName().contains(THREAD_NAME);
  }

  /**
   * Runs the tasks in parallel and waits for them, as {@link #executeAndWait} does. It does not
   * report whether the wait was interrupted.
   *
   * @param configuration the configuration that gives the executor service factory.
   * @param name the name of the {@link TestNGThreadFactory} that this method gives to the executor
   *     service factory.
   * @param tasks the tasks to run.
   * @param threadPoolSize the pool size that this method asks for.
   * @param timeout the time-out of the wait, in milliseconds. 0 means no time-out.
   */
  public static void execute(
      IConfiguration configuration,
      String name,
      List<? extends Runnable> tasks,
      int threadPoolSize,
      long timeout) {
    executeAndWait(configuration, name, tasks, threadPoolSize, timeout);
  }

  /**
   * Runs the tasks in parallel on an executor from the executor service factory of the
   * configuration, and waits for them.
   *
   * <p>When the time-out runs out, the wait ends, and the executor cancels the tasks that have not
   * ended. A task that has not started then never runs. A task that ignores the interrupt can still
   * run after this method returns (GITHUB-3809).
   *
   * @param configuration the configuration that gives the executor service factory.
   * @param name the name of the {@link TestNGThreadFactory} that this method gives to the executor
   *     service factory.
   * @param tasks the tasks to run.
   * @param threadPoolSize the pool size that this method asks for.
   * @param timeout the time-out of the wait, in milliseconds. 0 means no time-out.
   * @return {@code false} when the waiting thread was interrupted, otherwise {@code true}. It also
   *     returns {@code true} when the time-out runs out.
   */
  public static boolean executeAndWait(
      IConfiguration configuration,
      String name,
      List<? extends Runnable> tasks,
      int threadPoolSize,
      long timeout) {

    Utils.log(
        "ThreadUtil",
        2,
        "Starting executor timeOut:"
            + timeout
            + "ms"
            + " workers:"
            + tasks.size()
            + " threadPoolSize:"
            + threadPoolSize);
    ExecutorService pooledExecutor =
        configuration
            .getExecutorServiceFactory()
            .create(
                threadPoolSize,
                threadPoolSize,
                timeout,
                TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(),
                new TestNGThreadFactory(name));

    List<Callable<Object>> callables = new ArrayList<>();
    for (final Runnable task : tasks) {
      callables.add(
          () -> {
            task.run();
            return null;
          });
    }
    try {
      if (timeout != 0) {
        pooledExecutor.invokeAll(callables, timeout, TimeUnit.MILLISECONDS);
      } else {
        pooledExecutor.invokeAll(callables);
      }
      return true;
    } catch (InterruptedException handled) {
      Logger.getLogger(ThreadUtil.class).error(handled.getMessage(), handled);
      Thread.currentThread().interrupt();
      return false;
    } finally {
      pooledExecutor.shutdown();
    }
  }

  /**
   * Returns the name of the current thread and its hash code, as {@code name@hash}.
   *
   * @return the name and the hash code of the current thread.
   */
  public static String currentThreadInfo() {
    Thread thread = Thread.currentThread();
    return thread.getName() + "@" + thread.hashCode();
  }

  /**
   * Creates an executor for the invocations of a method with a time-out. The thread factories of
   * all such executors share one counter. So with the default executor service factory, no two of
   * their threads get the same name.
   *
   * @param config the configuration that gives the executor service factory.
   * @param threadCount the pool size that this method asks for.
   * @param threadFactoryName the name of the method. The thread factory puts {@code method=} and
   *     this name in each thread name.
   * @return the executor.
   */
  public static ExecutorService createExecutor(
      IConfiguration config, int threadCount, String threadFactoryName) {
    ThreadFactory tf =
        new TestNGThreadFactory("method=" + threadFactoryName, TIMED_INVOCATION_THREAD_NUMBER);
    return config
        .getExecutorServiceFactory()
        .create(
            threadCount, threadCount, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), tf);
  }
}
