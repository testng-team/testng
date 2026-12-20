package org.testng.timeout.samples.issue3809;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;

/** The first invocation ignores the interrupt, the others pass. The method allows 50% failures. */
public class PooledPercentageSample {

  public static final AtomicInteger calls = new AtomicInteger();

  @Test(invocationCount = 4, threadPoolSize = 4, timeOut = 300, successPercentage = 50)
  public void pooled() {
    if (calls.incrementAndGet() == 1) {
      new PooledHeldSample().pooled();
    }
  }
}
