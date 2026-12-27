package org.testng.otr.samples;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;

/** Four invocations on a pool. Two can fail, and two fail. */
public class PooledSuccessPercentageSample {

  private final AtomicInteger invocations = new AtomicInteger();

  @Test(invocationCount = 4, threadPoolSize = 2, successPercentage = 50)
  public void halfOfThemPass() {
    if (invocations.getAndIncrement() % 2 == 0) {
      throw new AssertionError("an even invocation");
    }
  }
}
