package org.testng.dataprovider.issue3895;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.Test;

/** Fails on the row of the first data provider call and passes on the row of the second. */
public class DynamicRetrySample {

  public static final List<Integer> SEEN = new CopyOnWriteArrayList<>();

  @Test(
      dataProviderDynamicClass = "org.testng.dataprovider.issue3895.DynamicRetryDataProvider",
      dataProvider = "dp",
      retryAnalyzer = Once.class)
  public void test(int value) {
    SEEN.add(value);
    if (value == 1) {
      throw new AssertionError("the first try fails, so that TestNG retries it");
    }
  }

  public static class Once implements IRetryAnalyzer {

    private boolean done;

    @Override
    public boolean retry(ITestResult result) {
      if (done) {
        return false;
      }
      done = true;
      return true;
    }
  }
}
