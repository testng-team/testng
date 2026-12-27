package org.testng.otr.samples;

import java.util.concurrent.CountDownLatch;
import org.testng.annotations.Test;

/** Tests that a time-out stops: one alone, and one that has a pool. */
public class TimeOutSample {

  @Test(timeOut = 100)
  public void neverEnds() throws InterruptedException {
    new CountDownLatch(1).await();
  }

  @Test(timeOut = 100, invocationCount = 2, threadPoolSize = 2)
  public void neverEndsOnAPool() throws InterruptedException {
    new CountDownLatch(1).await();
  }
}
