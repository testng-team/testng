package org.testng.timeout.samples.issue3836;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.Test;

/**
 * Ignores interruption after its own time-out until the test releases it. The hold is bounded so a
 * broken run cannot leave the thread behind for good.
 */
public class StubbornTimedSample {

  private static final long MAX_HOLD_MILLIS = 30_000L;

  private static volatile CountDownLatch release = new CountDownLatch(1);
  private static volatile @Nullable Thread worker;

  public static void reset() {
    release = new CountDownLatch(1);
    worker = null;
  }

  public static void release() {
    release.countDown();
  }

  public static @Nullable Thread worker() {
    return worker;
  }

  @Test(timeOut = 200)
  public void stubborn() {
    worker = Thread.currentThread();
    long end = System.currentTimeMillis() + MAX_HOLD_MILLIS;
    while (release.getCount() > 0 && System.currentTimeMillis() < end) {
      try {
        release.await(50, TimeUnit.MILLISECONDS);
      } catch (InterruptedException ignored) {
        // Keep running, as a method that ignores interruption does.
      }
    }
  }
}
