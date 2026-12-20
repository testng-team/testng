package org.testng.timeout.samples.issue3787;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/** Its first method ignores the interruption. The two others count each time they run. */
public class HeldThenCountedSample extends HeldSample {

  public static final AtomicInteger RUNS = new AtomicInteger();

  @Test(priority = 2)
  public void quick() {
    RUNS.incrementAndGet();
  }

  @Test(priority = 3)
  public void later() {
    RUNS.incrementAndGet();
  }
}
