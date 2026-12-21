package org.testng.timeout.samples.issue3809;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/** The @BeforeMethod of each invocation ignores the interrupt, so no test method starts. */
public class PooledHeldSetUpSample {

  @BeforeMethod
  public void setUp() {
    new PooledHeldSample().pooled();
  }

  @Test(invocationCount = 2, threadPoolSize = 2, timeOut = 300)
  public void pooled() {}
}
