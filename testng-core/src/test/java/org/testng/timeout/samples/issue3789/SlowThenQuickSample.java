package org.testng.timeout.samples.issue3789;

import org.testng.annotations.AfterTest;
import org.testng.annotations.Test;

/**
 * The suite time-out interrupts {@link #slow()}. The worker then runs {@link #quick()} and the
 * {@code @AfterTest}, which both end soon after.
 */
public class SlowThenQuickSample {

  @Test(priority = 1)
  public void slow() throws InterruptedException {
    Thread.sleep(30_000);
  }

  @Test(priority = 2)
  public void quick() {}

  @AfterTest
  public void tearDown() {}
}
