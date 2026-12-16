package org.testng.internal.thread;

import java.util.Collections;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Tells how each task of {@link ThreadUtil#executeAndWaitForOutcome} ended. */
public final class ExecutionOutcome {

  /** How one task ended. */
  public enum State {
    /** The task ended normally. */
    COMPLETED,
    /** The task threw. {@link Task#getCause()} gives the exception. */
    FAILED,
    /** The wait ended before the task. The task did not start, or got an interrupt. */
    CANCELLED
  }

  /** How one task ended, with its exception. */
  public static final class Task {
    private final State state;
    private final @Nullable Throwable cause;

    Task(State state, @Nullable Throwable cause) {
      this.state = state;
      this.cause = cause;
    }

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

  /** Returns how the task at {@code index}, in the order of the tasks given, ended. */
  public Task getTask(int index) {
    return tasks.get(index);
  }

  /** Returns the exception that interrupted the wait, or {@code null}. */
  public @Nullable InterruptedException getInterruption() {
    return interruption;
  }
}
