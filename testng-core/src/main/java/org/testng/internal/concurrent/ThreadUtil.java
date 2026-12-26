package org.testng.internal.concurrent;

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
    List<Callable<Object>> callables = new ArrayList<>(tasks.size());
    for (final Runnable task : tasks) {
      callables.add(
          () -> {
            task.run();
            return null;
          });
    }
    try {
      invokeAll(configuration, name, callables, threadPoolSize, timeout, 0);
      return true;
    } catch (InterruptedException handled) {
      Logger.getLogger(ThreadUtil.class).error(handled.getMessage(), handled);
      Thread.currentThread().interrupt();
      return false;
    }
  }

  /**
   * Runs the tasks in parallel, as {@link #executeAndWait} does, and tells how each one ended.
   * After a cancellation, it gives the cancelled tasks up to 250 ms to end.
   *
   * @param timeout the time to wait for the tasks, in milliseconds. 0 means no limit.
   * @return how each task ended, and the interruption of the wait, if any. After an interruption,
   *     the state of each task is the one seen when this method reads it, not at the cancellation:
   *     a cancelled task can still end normally in between. The caller must treat the interruption
   *     itself as a failure.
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
    List<ExecutionOutcome.Task> outcomes = new ArrayList<>(tasks.size());
    try {
      // The futures tell what the JDK saw at the deadline. A task that ends late stays cancelled.
      for (Future<Object> future :
          invokeAll(
              configuration,
              name,
              callables,
              threadPoolSize,
              timeout,
              CANCELLED_TASK_GRACE_MILLIS)) {
        outcomes.add(outcomeOf(future));
      }
      return new ExecutionOutcome(outcomes, null);
    } catch (InterruptedException interruption) {
      Logger.getLogger(ThreadUtil.class).error(interruption.getMessage(), interruption);
      Thread.currentThread().interrupt();
      for (int i = 0; i < tasks.size(); i++) {
        ended.compareAndSet(i, null, CANCELLED);
        outcomes.add(ended.get(i));
      }
      return new ExecutionOutcome(outcomes, interruption);
    }
  }

  /**
   * How long {@link #executeAndWaitForOutcome} waits for the cancelled tasks to end. A task that
   * ends in time keeps its results, and its teardown runs before the caller reads them.
   */
  private static final long CANCELLED_TASK_GRACE_MILLIS = 250;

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
   * end when the time-out runs out, when the wait is interrupted, or when a submission fails. After
   * a cancellation, it waits at most {@code graceMillis} for the pool to end.
   *
   * @return the futures of {@code invokeAll}, each one done.
   * @throws InterruptedException when the wait is interrupted.
   */
  private static List<Future<Object>> invokeAll(
      IConfiguration configuration,
      String name,
      List<Callable<Object>> callables,
      int threadPoolSize,
      long timeout,
      long graceMillis)
      throws InterruptedException {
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
      List<Future<Object>> futures =
          timeout != 0
              ? pooledExecutor.invokeAll(callables, timeout, TimeUnit.MILLISECONDS)
              : pooledExecutor.invokeAll(callables);
      if (graceMillis > 0 && futures.stream().anyMatch(Future::isCancelled)) {
        // A cancelled task can still end on its own: its results and its teardown then count.
        pooledExecutor.shutdown();
        pooledExecutor.awaitTermination(graceMillis, TimeUnit.MILLISECONDS);
      }
      return futures;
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
