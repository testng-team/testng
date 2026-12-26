package org.testng.otr.samples;

import org.testng.annotations.Test;

/** Tolerated failures. The causes of their exceptions are a cycle, or cannot be read. */
public class CyclicCausesSample {

  private static final class BrokenCause extends RuntimeException {
    @Override
    public synchronized Throwable getCause() {
      throw new IllegalStateException("getCause");
    }
  }

  private int cycles;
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
}
