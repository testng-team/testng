package com.example.ide;

import java.util.Arrays;
import org.testng.IConfigurationListener;
import org.testng.ITestListener;
import org.testng.ITestResult;

/** Prints one line for each result, as the protocol of an IDE does. */
public class ResultPrinter implements ITestListener, IConfigurationListener {

  @Override
  public void onTestSuccess(ITestResult result) {
    print("PASSED", result);
  }

  @Override
  public void onTestFailure(ITestResult result) {
    print("FAILED", result);
  }

  @Override
  public void onTestSkipped(ITestResult result) {
    print("SKIPPED", result);
  }

  @Override
  public void onConfigurationFailure(ITestResult result) {
    print("CONFIGURATION FAILED", result);
  }

  private static void print(String outcome, ITestResult result) {
    System.out.println(
        "RESULT "
            + outcome
            + " "
            + result.getTestClass().getRealClass().getSimpleName()
            + "."
            + result.getMethod().getMethodName()
            + Arrays.toString(result.getParameters()));
  }
}
