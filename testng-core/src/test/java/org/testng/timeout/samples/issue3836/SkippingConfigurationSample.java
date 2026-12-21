package org.testng.timeout.samples.issue3836;

import org.testng.SkipException;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/** Configuration methods with a time-out that skip on purpose. */
public final class SkippingConfigurationSample {

  private SkippingConfigurationSample() {}

  /** A before-method that skips. */
  public static class SkippingBefore {
    @BeforeMethod(timeOut = 1000)
    public void setUp() {
      throw new SkipException("skip on purpose");
    }

    @Test
    public void test() {}
  }

  /** An after-method that skips. */
  public static class SkippingAfter {
    @Test
    public void test() {}

    @AfterMethod(timeOut = 1000)
    public void tearDown() {
      throw new SkipException("skip on purpose");
    }
  }
}
