package org.testng.otr.samples;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * The first invocation fails, and the data provider fails when TestNG asks for the row of the
 * retry. The second invocation has the same row, and passes. It is not a retry of the first one.
 */
public class LostRetryThenNewInvocationSample {

  private int calls;
  private int runs;

  @DataProvider(cacheDataForTestRetries = false)
  public Object[][] rows() {
    if (++calls == 2) {
      throw new IllegalStateException("no row for the retry");
    }
    return new Object[][] {{"a"}};
  }

  @Test(dataProvider = "rows", invocationCount = 2, retryAnalyzer = RetryOnce.class)
  public void test(String row) {
    if (runs++ == 0) {
      throw new AssertionError(row);
    }
  }
}
