package org.testng.reporters;

import org.testng.ITestListener;
import org.testng.ITestResult;

/**
 * Prints one character for each test result: {@code .} for a pass, {@code F} for a failure, and
 * {@code S} for a skip. It prints nothing for a failure within the success percentage. It starts a
 * new line after the first character, and then after each 40 characters.
 */
public class DotTestListener implements ITestListener {
  private int m_count = 0;

  @Override
  public void onTestFailure(ITestResult tr) {
    log("F");
  }

  @Override
  public void onTestSkipped(ITestResult tr) {
    log("S");
  }

  @Override
  public void onTestSuccess(ITestResult tr) {
    log(".");
  }

  private void log(String string) {
    System.out.print(string);
    if (m_count++ % 40 == 0) {
      System.out.println();
    }
  }
}
