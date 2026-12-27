package org.testng.timeout.issue4055;

import org.testng.annotations.Test;
import org.testng.internal.thread.ThreadTimeoutException;

public class CyclicCauseSample {

  /**
   * Is equal to each other exception of this class. A search in the causes that never ends gets an
   * error after {@link #MAX_READS} reads, so it cannot leave a thread that runs forever.
   */
  private static final class EqualException extends RuntimeException {

    private static final int MAX_READS = 10_000;

    private int reads;

    @Override
    public synchronized Throwable getCause() {
      if (++reads > MAX_READS) {
        throw new AssertionError("The search in the causes does not end");
      }
      return super.getCause();
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof EqualException;
    }

    @Override
    public int hashCode() {
      return 1;
    }
  }

  @Test
  public void failure() {
    RuntimeException first = new EqualException();
    RuntimeException second = new EqualException();
    first.initCause(second);
    second.initCause(first);
    throw first;
  }

  @Test
  public void timeOut() {
    RuntimeException first = new EqualException();
    RuntimeException second = new EqualException();
    first.initCause(second);
    second.initCause(new ThreadTimeoutException("time-out", first));
    throw first;
  }
}
