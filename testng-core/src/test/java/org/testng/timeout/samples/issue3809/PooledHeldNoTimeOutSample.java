package org.testng.timeout.samples.issue3809;

import org.testng.annotations.Test;

/** As {@link PooledHeldSample}, but the method has no time-out of its own. */
public class PooledHeldNoTimeOutSample {

  @Test(invocationCount = 4, threadPoolSize = 2)
  public void pooled() {
    new PooledHeldSample().pooled();
  }
}
