package org.testng.internal.thread;

import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Tells how a wait for a group of tasks ended, and how each task ended.
 *
 * <p>The two parts are independent. A wait that ends normally does not mean that each task ended
 * normally. A task that the executor cancelled does not tell, on its own, that a time-out ran out.
 * Use {@link #getWait()} for the first question, and {@link #getTask(int)} for the second.
 *
 * <p>A task that ended does not mean that TestNG recorded every result of the task. The caller
 * checks the results itself.
 */
public final class ExecutionOutcome {

  /** How the wait for the tasks ended. */
  public enum Wait {
    /** Every task ended before the wait ended. */
    COMPLETED,
    /** The time-out of the wait ran out before every task ended. */
    DEADLINE_EXCEEDED,
    /** Another thread interrupted the thread that waited. */
    INTERRUPTED
  }

  /** How one task ended, as the thread that waited saw it. */
  public enum TaskState {
    /** The task did not start. The executor cancelled it before a thread ran it. */
    NOT_STARTED,
    /** The task started, and it had not ended when the wait ended. It can still be running. */
    RUNNING,
    /** The task ended normally. */
    COMPLETED,
    /** The task ended on an exception. {@link Task#getCause()} gives that exception. */
    FAILED
  }

  /** How one task ended, and the exception that ended it, if any. */
  public static final class Task {
    private final TaskState state;
    private final @Nullable Throwable cause;

    Task(TaskState state, @Nullable Throwable cause) {
      this.state = state;
      this.cause = cause;
    }

    /** Returns how the task ended. */
    public TaskState getState() {
      return state;
    }

    /**
     * Returns the exception that the task threw.
     *
     * @return the original exception, not a wrapper. It is {@code null} unless the state is {@link
     *     TaskState#FAILED}.
     */
    public @Nullable Throwable getCause() {
      return cause;
    }
  }

  private final Wait wait;
  private final @Nullable InterruptedException interruption;
  private final List<Task> tasks;

  ExecutionOutcome(Wait wait, @Nullable InterruptedException interruption, List<Task> tasks) {
    this.wait = wait;
    this.interruption = interruption;
    this.tasks = Collections.unmodifiableList(tasks);
  }

  /** Returns how the wait ended. */
  public Wait getWait() {
    return wait;
  }

  /**
   * Returns the exception that ended the wait.
   *
   * @return the exception, or {@code null} unless the wait is {@link Wait#INTERRUPTED}.
   */
  public @Nullable InterruptedException getInterruption() {
    return interruption;
  }

  /**
   * Returns how a task ended.
   *
   * @param index the position of the task in the list that the caller gave.
   * @return the outcome of that task.
   */
  public Task getTask(int index) {
    return tasks.get(index);
  }

  /** Returns the number of tasks. */
  public int size() {
    return tasks.size();
  }
}
