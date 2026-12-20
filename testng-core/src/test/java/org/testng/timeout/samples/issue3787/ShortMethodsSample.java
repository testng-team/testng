package org.testng.timeout.samples.issue3787;

import org.testng.annotations.Test;

/** Three methods of 600 ms. Each one ends well within a time-out of 1 second. */
public class ShortMethodsSample {

  @Test(priority = 1)
  public void a() throws InterruptedException {
    Thread.sleep(600);
  }

  @Test(priority = 2)
  public void b() throws InterruptedException {
    Thread.sleep(600);
  }

  @Test(priority = 3)
  public void c() throws InterruptedException {
    Thread.sleep(600);
  }
}
