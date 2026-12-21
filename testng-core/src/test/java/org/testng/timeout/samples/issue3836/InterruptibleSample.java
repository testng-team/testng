package org.testng.timeout.samples.issue3836;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/**
 * {@link #first()} sleeps much longer than the suite time-out, and stops when it is interrupted.
 * {@link #second()} runs only after it.
 */
public class InterruptibleSample {

  private static volatile CountDownLatch interrupted = new CountDownLatch(1);
  private static volatile boolean secondRan;

  public static void reset() {
    interrupted = new CountDownLatch(1);
    secondRan = false;
  }

  /** Waits until {@link #first()} is interrupted, for at most {@code millis}. */
  public static boolean awaitInterruption(long millis) throws InterruptedException {
    return interrupted.await(millis, TimeUnit.MILLISECONDS);
  }

  public static boolean secondRan() {
    return secondRan;
  }

  @Test
  public void first() throws InterruptedException {
    try {
      Thread.sleep(20_000);
    } catch (InterruptedException e) {
      interrupted.countDown();
      throw e;
    }
  }

  @Test(dependsOnMethods = "first", alwaysRun = true)
  public void second() {
    secondRan = true;
  }
}
