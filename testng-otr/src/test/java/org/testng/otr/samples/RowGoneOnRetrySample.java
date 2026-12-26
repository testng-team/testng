package org.testng.otr.samples;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** TestNG calls the data provider again for the retry, and the data provider fails. */
public class RowGoneOnRetrySample {

  private int calls;

  @DataProvider(cacheDataForTestRetries = false)
  public Object[][] rows() {
    if (calls++ > 0) {
      throw new IllegalStateException("the rows can be read only once");
    }
    return new Object[][] {{"a"}, {"b"}};
  }

  @Test(dataProvider = "rows", retryAnalyzer = RetryOnce.class)
  public void test(String row) {
    if (row.equals("b")) {
      throw new AssertionError(row);
    }
  }
}
