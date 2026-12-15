package org.testng.internal.thread;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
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
   * @see #executeAndWaitForOutcome
   */
  public static boolean executeAndWait(
      IConfiguration configuration,
      String name,
      List<? extends Runnable> tasks,
      int threadPoolSize,
      long timeout) {
    ExecutionOutcome outcome =
        executeAndWaitForOutcome(configuration, name, tasks, threadPoolSize, timeout);
    return outcome.getWait() != ExecutionOutcome.Wait.INTERRUPTED;
  }

  /**
   * Runs the tasks in parallel, waits for them, and tells how each one ended.
   *
   * <p>When the time-out runs out, or when another thread interrupts the current thread, this
   * method cancels each task that has not ended. A task that did not start then never starts. A
   * running task gets an interrupt, and it can ignore it. This method does not wait for such a
   * task. An interrupt of the current thread stays set when this method returns.
   *
   * @param configuration the configuration that gives the factory of the thread pool.
   * @param name the name of the threads of the pool.
   * @param tasks the tasks to run.
   * @param threadPoolSize the number of threads of the pool.
   * @param timeout the time to wait for the tasks, in milliseconds. 0 means no limit.
   * @return how the wait ended, and how each task ended, in the order of {@code tasks}.
   */
  public static ExecutionOutcome executeAndWaitForOutcome(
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

    // A cancelled FutureTask does not tell if it started. Each task sets its flag when it starts.
    List<AtomicBoolean> started = new ArrayList<>(tasks.size());
    List<Future<?>> futures = new ArrayList<>(tasks.size());
    // Stays null until the wait ends. A submission that fails then cancels the accepted tasks too.
    ExecutionOutcome.Wait wait = null;
    InterruptedException interruption = null;
    try {
      for (final Runnable task : tasks) {
        AtomicBoolean flag = new AtomicBoolean();
        started.add(flag);
        futures.add(
            pooledExecutor.submit(
                () -> {
                  flag.set(true);
                  task.run();
                }));
      }
      wait = awaitAll(futures, timeout);
    } catch (InterruptedException handled) {
      Logger.getLogger(ThreadUtil.class).error(handled.getMessage(), handled);
      wait = ExecutionOutcome.Wait.INTERRUPTED;
      interruption = handled;
    } finally {
      if (wait != ExecutionOutcome.Wait.COMPLETED) {
        // As `invokeAll` does: a task that has not ended does not run on after the wait.
        futures.forEach(future -> future.cancel(true));
      }
      pooledExecutor.shutdown();
    }
    List<ExecutionOutcome.Task> outcomes = new ArrayList<>(futures.size());
    for (int i = 0; i < futures.size(); i++) {
      outcomes.add(outcomeOf(futures.get(i), started.get(i).get()));
    }
    if (interruption != null) {
      Thread.currentThread().interrupt();
    }
    return new ExecutionOutcome(wait, interruption, outcomes);
  }

  /**
   * Waits for each future, until the time-out runs out.
   *
   * @return {@link ExecutionOutcome.Wait#COMPLETED} when every future ended, or {@link
   *     ExecutionOutcome.Wait#DEADLINE_EXCEEDED} when the time-out ran out first.
   */
  private static ExecutionOutcome.Wait awaitAll(List<Future<?>> futures, long timeout)
      throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout);
    for (Future<?> future : futures) {
      if (future.isDone()) {
        continue;
      }
      try {
        if (timeout == 0) {
          future.get();
        } else {
          long remaining = deadline - System.nanoTime();
          if (remaining <= 0) {
            return ExecutionOutcome.Wait.DEADLINE_EXCEEDED;
          }
          future.get(remaining, TimeUnit.NANOSECONDS);
        }
      } catch (ExecutionException | CancellationException ended) {
        // The task ended. The loop after the wait reads how it ended.
      } catch (TimeoutException ranOut) {
        return ExecutionOutcome.Wait.DEADLINE_EXCEEDED;
      }
    }
    return ExecutionOutcome.Wait.COMPLETED;
  }

  private static ExecutionOutcome.Task outcomeOf(Future<?> future, boolean started) {
    if (future.isCancelled()) {
      return new ExecutionOutcome.Task(
          started ? ExecutionOutcome.TaskState.RUNNING : ExecutionOutcome.TaskState.NOT_STARTED,
          null);
    }
    if (!future.isDone()) {
      return new ExecutionOutcome.Task(ExecutionOutcome.TaskState.RUNNING, null);
    }
    try {
      future.get();
      return new ExecutionOutcome.Task(ExecutionOutcome.TaskState.COMPLETED, null);
    } catch (ExecutionException e) {
      // A FutureTask that fails always has a cause: the exception of the task itself.
      return new ExecutionOutcome.Task(
          ExecutionOutcome.TaskState.FAILED, Objects.requireNonNull(e.getCause()));
    } catch (InterruptedException e) {
      // A done future does not block, so get() cannot be interrupted here. Keep the status anyway.
      Thread.currentThread().interrupt();
      return new ExecutionOutcome.Task(ExecutionOutcome.TaskState.RUNNING, null);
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
