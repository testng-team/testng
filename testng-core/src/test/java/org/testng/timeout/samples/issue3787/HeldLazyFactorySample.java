package org.testng.timeout.samples.issue3787;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/**
 * A lazy {@code @Factory}. The constructor of the first instance ignores the interruption until the
 * test releases it.
 */
public class HeldLazyFactorySample {

  @Factory(dataProvider = "ids", lazy = Lazy.TRUE)
  public HeldLazyFactorySample(int id) {
    if (id == 1) {
      new HeldSample().held();
    }
  }

  @DataProvider
  public static Object[][] ids() {
    return new Object[][] {{1}, {2}, {3}};
  }

  @Test
  public void t() {}
}
