package org.testng.internal.concurrent;

/**
 * Wraps an exception that a task on another thread threw. For example, it carries the cause of an
 * {@code ExecutionException}.
 */
public class ThreadExecutionException extends Exception {

  private static final long serialVersionUID = -7766644143333236263L;

  /**
   * Creates the exception.
   *
   * @param t the exception that the task threw.
   */
  public ThreadExecutionException(Throwable t) {
    super(t);
  }
}
