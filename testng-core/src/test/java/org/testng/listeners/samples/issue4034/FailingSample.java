package org.testng.listeners.samples.issue4034;

import org.testng.annotations.Test;

public class FailingSample {
  private int calls;

  @Test
  public void fails() {
    throw new AssertionError();
  }

  @Test(dependsOnMethods = "fails")
  public void isSkipped() {}

  @Test(invocationCount = 2, successPercentage = 50)
  public void failsOnce() {
    calls++;
    if (calls == 1) {
      throw new AssertionError();
    }
  }

  @Test(timeOut = 10)
  public void takesTooLong() throws InterruptedException {
    Thread.sleep(10_000);
  }
}
