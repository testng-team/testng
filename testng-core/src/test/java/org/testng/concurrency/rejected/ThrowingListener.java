package org.testng.concurrency.rejected;

import org.testng.ITestListener;
import org.testng.ITestResult;

/** Throws from one listener call for the method {@code first}. */
public class ThrowingListener implements ITestListener {

  enum Call {
    ON_TEST_START,
    ON_TEST_SKIPPED,
    ON_TEST_SKIPPED_WITH_ASSERTION_ERROR
  }

  private final Call call;

  ThrowingListener(Call call) {
    this.call = call;
  }

  @Override
  public void onTestStart(ITestResult result) {
    if (call == Call.ON_TEST_START && isFirst(result)) {
      throw new IllegalStateException("onTestStart throws on purpose");
    }
  }

  @Override
  public void onTestSkipped(ITestResult result) {
    if (!isFirst(result)) {
      return;
    }
    if (call == Call.ON_TEST_SKIPPED) {
      throw new IllegalStateException("onTestSkipped throws on purpose");
    }
    if (call == Call.ON_TEST_SKIPPED_WITH_ASSERTION_ERROR) {
      throw new AssertionError("onTestSkipped fails on purpose");
    }
  }

  private static boolean isFirst(ITestResult result) {
    return result.getMethod().getMethodName().equals("first");
  }
}
