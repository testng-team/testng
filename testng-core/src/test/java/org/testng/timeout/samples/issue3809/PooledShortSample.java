package org.testng.timeout.samples.issue3809;

import org.testng.annotations.Test;

/** Each invocation ends within its time-out. Together they take longer than one time-out. */
public class PooledShortSample {

  @Test(invocationCount = 6, threadPoolSize = 2, timeOut = 300)
  public void pooled() throws InterruptedException {
    Thread.sleep(200);
  }
}
