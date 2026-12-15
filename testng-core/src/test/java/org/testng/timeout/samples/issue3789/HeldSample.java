package org.testng.timeout.samples.issue3789;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/**
 * Holds its method until the test releases it, and ignores interruption while it waits. A hold ends
 * after {@link #MAX_HOLD_MILLIS} at the latest, so a broken test cannot wedge the fork.
 */
public class HeldSample {

  private static final long MAX_HOLD_MILLIS = 30_000L;

  public static volatile CountDownLatch entered = new CountDownLatch(1);
  public static volatile CountDownLatch release = new CountDownLatch(1);
  public static volatile CountDownLatch returned = new CountDownLatch(1);

  /** Starts a new run with fresh latches. */
  public static void arm() {
    entered = new CountDownLatch(1);
    release = new CountDownLatch(1);
    returned = new CountDownLatch(1);
  }

  @Test
  public void held() {
    CountDownLatch latch = release;
    entered.countDown();
    try {
      long end = System.currentTimeMillis() + MAX_HOLD_MILLIS;
      while (latch.getCount() > 0 && System.currentTimeMillis() < end) {
        try {
          latch.await(50, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
          // Keep going, as a method that ignores interruption does.
        }
      }
    } finally {
      returned.countDown();
    }
  }
}
