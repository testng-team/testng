package org.testng.otr.samples;

import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

/** Asks for one retry. */
public class RetryOnce implements IRetryAnalyzer {

  private boolean retried;

  @Override
  public boolean retry(ITestResult result) {
    boolean retry = !retried;
    retried = true;
    return retry;
  }
}
