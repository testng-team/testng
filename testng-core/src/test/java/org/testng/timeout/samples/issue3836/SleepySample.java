package org.testng.timeout.samples.issue3836;

import org.testng.annotations.Test;

public class SleepySample {

  @Test
  public void first() throws InterruptedException {
    Thread.sleep(100);
  }

  @Test
  public void second() throws InterruptedException {
    Thread.sleep(100);
  }

  @Test
  public void third() throws InterruptedException {
    Thread.sleep(100);
  }
}
