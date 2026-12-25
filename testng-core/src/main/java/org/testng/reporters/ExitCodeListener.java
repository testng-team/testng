package org.testng.reporters;

import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.internal.IResultListener2;

/**
 * A listener that does nothing. TestNG does not use it. TestNG finds the exit code with {@link
 * org.testng.internal.ExitCodeListener}.
 *
 * @deprecated Implement {@link org.testng.ITestListener} and {@link
 *     org.testng.IConfigurationListener} directly. {@link IResultListener2}, which this class
 *     implements, joins these two interfaces and adds no methods, but it is internal. TestNG 9.0
 *     removes this class.
 */
@Deprecated(forRemoval = true, since = "7.10.0")
public class ExitCodeListener implements IResultListener2 {

  @Override
  public void onTestFailure(ITestResult result) {
    setHasRunTests();
  }

  @Override
  public void onTestSkipped(ITestResult result) {
    setHasRunTests();
  }

  @Override
  public void onTestFailedButWithinSuccessPercentage(ITestResult result) {
    setHasRunTests();
  }

  @Override
  public void onTestSuccess(ITestResult result) {
    setHasRunTests();
  }

  @Override
  public void onStart(ITestContext context) {
    setHasRunTests();
  }

  @Override
  public void onTestStart(ITestResult result) {
    setHasRunTests();
  }

  private void setHasRunTests() {}

  /** @see org.testng.IConfigurationListener#onConfigurationFailure(org.testng.ITestResult) */
  @Override
  public void onConfigurationFailure(ITestResult itr) {}

  /** @see org.testng.IConfigurationListener#onConfigurationSkip(org.testng.ITestResult) */
  @Override
  public void onConfigurationSkip(ITestResult itr) {}

  /** @see org.testng.IConfigurationListener#onConfigurationSuccess(org.testng.ITestResult) */
  @Override
  public void onConfigurationSuccess(ITestResult itr) {}
}
