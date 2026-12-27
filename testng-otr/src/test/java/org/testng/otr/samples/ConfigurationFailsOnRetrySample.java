package org.testng.otr.samples;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** The first row fails. Its retry never runs, because the configuration method fails before it. */
public class ConfigurationFailsOnRetrySample {

  private int configurations;

  @DataProvider
  public Object[][] rows() {
    return new Object[][] {{"a"}};
  }

  @BeforeMethod
  public void failsTheSecondTime() {
    if (configurations++ > 0) {
      throw new IllegalStateException("no database");
    }
  }

  @Test(dataProvider = "rows", retryAnalyzer = RetryOnce.class)
  public void test(String row) {
    throw new AssertionError(row);
  }
}
