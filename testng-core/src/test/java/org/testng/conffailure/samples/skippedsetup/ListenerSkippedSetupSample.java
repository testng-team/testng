package org.testng.conffailure.samples.skippedsetup;

import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * A setup that an {@link IInvokedMethodListener} skips by marking the result as skipped, without a
 * throwable. The test after it must be skipped too, as it is when the listener throws a {@code
 * SkipException} instead.
 */
public class ListenerSkippedSetupSample {

  @BeforeMethod
  public void setUp() {}

  @Test
  public void test() {}

  /** Marks every configuration method as skipped. */
  public static class SkipConfigurationListener implements IInvokedMethodListener {

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult result) {
      if (method.isConfigurationMethod()) {
        result.setStatus(ITestResult.SKIP);
      }
    }
  }
}
