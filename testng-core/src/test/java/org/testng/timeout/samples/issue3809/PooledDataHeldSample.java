package org.testng.timeout.samples.issue3809;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Each invocation runs two rows. The first row passes, the second ignores the interrupt until the
 * test releases it, as in {@link PooledHeldSample}.
 */
public class PooledDataHeldSample {

  @DataProvider
  public Object[][] rows() {
    return new Object[][] {{false}, {true}};
  }

  @Test(invocationCount = 2, threadPoolSize = 2, timeOut = 300, dataProvider = "rows")
  public void pooled(boolean hold) {
    if (hold) {
      new PooledHeldSample().pooled();
    }
  }
}
