package org.testng.timeout.samples.issue3787;

import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/** Its {@code @BeforeClass} has no time-out, and runs longer than those of the test methods. */
public class SlowBeforeClassSample {

  @BeforeClass
  public void setUp() throws InterruptedException {
    Thread.sleep(3000);
  }

  @Test(timeOut = 1000)
  public void a() {}

  @Test(timeOut = 1000)
  public void b() {}
}
