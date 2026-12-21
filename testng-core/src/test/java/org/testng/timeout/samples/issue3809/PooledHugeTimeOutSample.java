package org.testng.timeout.samples.issue3809;

import org.testng.annotations.Test;

/** The time-out of the pool, one time-out of the method for each wave, exceeds a long. */
public class PooledHugeTimeOutSample {

  @Test(invocationCount = 4, threadPoolSize = 2, timeOut = Long.MAX_VALUE / 2)
  public void pooled() {}
}
