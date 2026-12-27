package org.testng.otr.samples;

import java.io.PrintWriter;
import org.testng.annotations.Test;
import org.testng.internal.thread.ThreadTimeoutException;

/** Tolerated failures. The causes of their exceptions never end, change, or cannot be read. */
public class CyclicCausesSample {

  private static final class BrokenCause extends RuntimeException {
    @Override
    public synchronized Throwable getCause() {
      throw new IllegalStateException("getCause");
    }
  }

  /** Has no cause at the first read, and is its own cause after that. */
  private static final class ChangingCause extends RuntimeException {
    private int reads;

    @Override
    public synchronized Throwable getCause() {
      return reads++ == 0 ? null : this;
    }

    @Override
    public void printStackTrace(PrintWriter out) {
      // The usual code reads the cause.
    }
  }

  /** Each read of the cause gives a new exception. */
  private static final class EndlessCause extends RuntimeException {
    @Override
    public synchronized Throwable getCause() {
      return new EndlessCause();
    }

    @Override
    public void printStackTrace(PrintWriter out) {
      // The usual code never ends.
    }
  }

  private int cycles;
  private int timeOuts;
  private int changingCauses;
  private int endlessCauses;
  private int brokenCauses;

  @Test(invocationCount = 2, successPercentage = 50)
  public void cycle() {
    if (cycles++ > 0) {
      return;
    }
    Exception first = new IllegalStateException("first");
    first.initCause(new IllegalStateException("second", first));
    throw new IllegalStateException("top", first);
  }

  @Test(invocationCount = 2, successPercentage = 50)
  public void brokenCause() {
    if (brokenCauses++ == 0) {
      throw new BrokenCause();
    }
  }

  @Test(invocationCount = 2, successPercentage = 50)
  public void timeOutInACycle() throws ThreadTimeoutException {
    if (timeOuts++ == 0) {
      RuntimeException cause = new IllegalStateException("cause");
      ThreadTimeoutException timeOut = new ThreadTimeoutException("time-out", cause);
      cause.initCause(timeOut);
      throw timeOut;
    }
  }

  @Test(invocationCount = 2, successPercentage = 50)
  public void changingCause() {
    if (changingCauses++ == 0) {
      throw new ChangingCause();
    }
  }

  @Test(invocationCount = 2, successPercentage = 50)
  public void endlessCause() {
    if (endlessCauses++ == 0) {
      throw new EndlessCause();
    }
  }
}
