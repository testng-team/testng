package org.testng.timeout.samples.issue3787;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * Its {@code @BeforeMethod} runs longer than the time-out of the test method, and within its own.
 */
public class SlowBeforeMethodSample {

  @BeforeMethod(timeOut = 5000)
  public void setUp() throws InterruptedException {
    Thread.sleep(2000);
  }

  @Test(timeOut = 1000)
  public void test() {}
}
