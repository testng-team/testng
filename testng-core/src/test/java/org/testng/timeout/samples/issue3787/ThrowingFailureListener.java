package org.testng.timeout.samples.issue3787;

import org.testng.ITestListener;
import org.testng.ITestResult;

/** Throws when it hears of a failure, as a listener with a bug does. */
public class ThrowingFailureListener implements ITestListener {

  @Override
  public void onTestFailure(ITestResult result) {
    throw new IllegalStateException("listener bug for " + result.getName());
  }
}
