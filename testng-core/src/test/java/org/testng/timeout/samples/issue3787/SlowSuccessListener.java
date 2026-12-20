package org.testng.timeout.samples.issue3787;

import org.testng.ITestListener;
import org.testng.ITestResult;

/** Takes 1500 ms to hear of each success, as a listener that reports to a slow server does. */
public class SlowSuccessListener implements ITestListener {

  @Override
  public void onTestSuccess(ITestResult result) {
    try {
      Thread.sleep(1500);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
