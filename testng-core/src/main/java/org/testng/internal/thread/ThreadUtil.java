package org.testng.internal.thread;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.jspecify.annotations.Nullable;
import org.testng.internal.IConfiguration;
import org.testng.internal.Utils;
import org.testng.log4testng.Logger;

/** A helper class to interface TestNG concurrency usage. */
public class ThreadUtil {

  public static final String THREAD_NAME = "TestNG";

  // Each timed invocation gets an executor of its own, and one that ignores its time-out keeps
  // running beside the next. These executors share one counter, so no two of their threads share a
  // name (GITHUB-2091).
  private static final AtomicInteger TIMED_INVOCATION_THREAD_NUMBER = new AtomicInteger(1);

  /** @return true if the current thread was created by TestNG. */
  public static boolean isTestNGThread() {
    return Thread.currentThread().getName().contains(THREAD_NAME);
  }

  /**
   * Parallel execution of the <code>tasks</code>. The startup is synchronized so this method
   * emulates a load test.
   *
   * @param tasks the list of tasks to be run
   * @param threadPoolSize the size of the parallel threads to be used to execute the tasks
   * @param timeout a maximum timeout to wait for tasks finalization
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
   * Runs the tasks in parallel and waits for them.
   *
   * @param tasks the list of tasks to be run
   * @param threadPoolSize the size of the parallel threads to be used to execute the tasks
   * @param timeout a maximum timeout to wait for tasks finalization
   * @return {@code false} if the waiting thread was interrupted, otherwise {@code true}
   */
  public static boolean executeAndWait(
      IConfiguration configuration,
      String name,
      List<? extends Runnable> tasks,
      int threadPoolSize,
      long timeout) {
    List<Callable<Object>> callables = new ArrayList<>(tasks.size());
    for (final Runnable task : tasks) {
      callables.add(
          () -> {
            task.run();
            return null;
          });
    }
    return invokeAll(configuration, name, callables, threadPoolSize, timeout, new ArrayList<>())
        == null;
  }

  /**
   * Runs the tasks in parallel, as {@link #executeAndWait} does, and tells how each one ended.
   *
   * @param timeout the time to wait for the tasks, in milliseconds. 0 means no limit.
   * @return how each task ended, and the interruption of the wait, if any.
   */
  public static ExecutionOutcome executeAndWaitForOutcome(
      IConfiguration configuration,
      String name,
      List<? extends Runnable> tasks,
      int threadPoolSize,
      long timeout) {
    // invokeAll returns no future when the wait is interrupted. Each task then keeps its own
    // outcome, and the tasks that did not end before the wait are cancelled.
    AtomicReferenceArray<ExecutionOutcome.Task> ended = new AtomicReferenceArray<>(tasks.size());
    List<Callable<Object>> callables = new ArrayList<>(tasks.size());
    for (int i = 0; i < tasks.size(); i++) {
      int index = i;
      Runnable task = tasks.get(i);
      callables.add(
          () -> {
            try {
              task.run();
            } catch (RuntimeException | Error e) {
              ended.compareAndSet(index, null, failed(e));
              throw e;
            }
            ended.compareAndSet(index, null, COMPLETED);
            return null;
          });
    }
    List<Future<Object>> futures = new ArrayList<>(tasks.size());
    InterruptedException interruption =
        invokeAll(configuration, name, callables, threadPoolSize, timeout, futures);
    List<ExecutionOutcome.Task> outcomes = new ArrayList<>(tasks.size());
    for (int i = 0; i < tasks.size(); i++) {
      if (interruption == null) {
        // The futures tell what the JDK saw at the deadline. A task that ends late stays cancelled.
        outcomes.add(outcomeOf(futures.get(i)));
      } else {
        ended.compareAndSet(i, null, CANCELLED);
        outcomes.add(ended.get(i));
      }
    }
    return new ExecutionOutcome(outcomes, interruption);
  }

  private static final ExecutionOutcome.Task COMPLETED =
      new ExecutionOutcome.Task(ExecutionOutcome.State.COMPLETED, null);
  private static final ExecutionOutcome.Task CANCELLED =
      new ExecutionOutcome.Task(ExecutionOutcome.State.CANCELLED, null);

  private static ExecutionOutcome.Task failed(Throwable cause) {
    return new ExecutionOutcome.Task(ExecutionOutcome.State.FAILED, cause);
  }

  /** Reads a future that {@code invokeAll} returned. Each one is done. */
  private static ExecutionOutcome.Task outcomeOf(Future<Object> future) {
    if (future.isCancelled()) {
      return CANCELLED;
    }
    try {
      future.get();
      return COMPLETED;
    } catch (ExecutionException e) {
      return failed(Objects.requireNonNull(e.getCause(), "a failed task has a cause"));
    } catch (InterruptedException e) {
      // A done future does not block. Keep the interrupt status anyway.
      Thread.currentThread().interrupt();
      return CANCELLED;
    }
  }

  /**
   * Runs the callables with {@link ExecutorService#invokeAll}, which cancels the tasks that did not
   * end when the time-out runs out, when the wait is interrupted, or when a submission fails.
   *
   * @param futures receives the futures of {@code invokeAll}, when the wait is not interrupted.
   * @return the exception that interrupted the wait, or {@code null}. The interrupt status of the
   *     current thread stays set.
   */
  private static @Nullable InterruptedException invokeAll(
      IConfiguration configuration,
      String name,
      List<Callable<Object>> callables,
      int threadPoolSize,
      long timeout,
      List<Future<Object>> futures) {
    Utils.log(
        "ThreadUtil",
        2,
        "Starting executor timeOut:"
            + timeout
            + "ms"
            + " workers:"
            + callables.size()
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
    try {
      if (timeout != 0) {
        futures.addAll(pooledExecutor.invokeAll(callables, timeout, TimeUnit.MILLISECONDS));
      } else {
        futures.addAll(pooledExecutor.invokeAll(callables));
      }
      return null;
    } catch (InterruptedException handled) {
      Logger.getLogger(ThreadUtil.class).error(handled.getMessage(), handled);
      Thread.currentThread().interrupt();
      return handled;
    } finally {
      pooledExecutor.shutdown();
    }
  }

  /** Returns a readable name of the current executing thread. */
  public static String currentThreadInfo() {
    Thread thread = Thread.currentThread();
    return thread.getName() + "@" + thread.hashCode();
  }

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
