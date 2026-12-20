package org.testng.timeout.samples.issue3787;

import org.testng.ITestResult;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/** Its {@code @BeforeMethod} raises the time-out of the test method while the graph runs. */
public class RaisedTimeOutSample {

  @BeforeMethod
  public void raise(ITestResult result) {
    result.getMethod().setTimeOut(10_000);
  }

  @Test
  public void slow() throws InterruptedException {
    Thread.sleep(2000);
  }
}
