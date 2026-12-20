package org.testng.timeout.samples.issue3809;

import org.testng.annotations.Test;

/**
 * Each invocation ends well within its time-out, with a margin of 600 ms for a slow runner.
 * Together, the three waves take longer than one time-out.
 */
public class PooledShortSample {

  @Test(invocationCount = 6, threadPoolSize = 2, timeOut = 1000)
  public void pooled() throws InterruptedException {
    Thread.sleep(400);
  }
}
