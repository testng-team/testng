package org.testng.otr.samples;

import org.testng.annotations.Test;

/** Four invocations. Two can fail, and two fail. */
public class SuccessPercentageSample {

  private int invocations;

  @Test(invocationCount = 4, successPercentage = 50)
  public void halfOfThemPass() {
    if (invocations++ % 2 == 0) {
      throw new AssertionError("an even invocation");
    }
  }
}
