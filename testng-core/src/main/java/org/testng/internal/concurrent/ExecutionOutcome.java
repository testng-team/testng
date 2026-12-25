package org.testng.internal.concurrent;

import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Holds the state of each task of {@link ThreadUtil#executeAndWaitForOutcome}. */
public final class ExecutionOutcome {

  /** The state of one task. */
  public enum State {
    /** The task ended normally. */
    COMPLETED,
    /** The task threw. {@link Task#getCause()} gives the exception. */
    FAILED,
    /** The wait ended before the task. The task did not start, or got an interrupt. */
    CANCELLED
  }

  /** The state of one task, with its exception. */
  public static final class Task {
    private final State state;
    private final @Nullable Throwable cause;

    Task(State state, @Nullable Throwable cause) {
      this.state = state;
      this.cause = cause;
    }

    /** Returns the state of the task. */
    public State getState() {
      return state;
    }

    /** Returns the exception of a {@link State#FAILED} task, or {@code null}. */
    public @Nullable Throwable getCause() {
      return cause;
    }
  }

  private final List<Task> tasks;
  private final @Nullable InterruptedException interruption;

  ExecutionOutcome(List<Task> tasks, @Nullable InterruptedException interruption) {
    this.tasks = Collections.unmodifiableList(tasks);
    this.interruption = interruption;
  }

  /** Returns the task at {@code index}, in the order of the tasks given. */
  public Task getTask(int index) {
    return tasks.get(index);
  }

  /** Returns the exception that interrupted the wait, or {@code null}. */
  public @Nullable InterruptedException getInterruption() {
    return interruption;
  }
}
