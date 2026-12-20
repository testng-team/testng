package org.testng.timeout.samples.issue3787;

import org.testng.annotations.Test;

/** One method that runs longer than the time-out of 1 000 ms that the other tests use. */
public class LongMethodSample {

  @Test
  public void slow() throws InterruptedException {
    Thread.sleep(1500);
  }
}
