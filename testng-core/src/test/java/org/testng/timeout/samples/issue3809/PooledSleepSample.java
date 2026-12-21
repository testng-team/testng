package org.testng.timeout.samples.issue3809;

import org.testng.annotations.Test;

/** Each invocation sleeps longer than its time-out, and ends on the interrupt. */
public class PooledSleepSample {

  @Test(invocationCount = 4, threadPoolSize = 2, timeOut = 300)
  public void pooled() throws InterruptedException {
    Thread.sleep(800);
  }
}
