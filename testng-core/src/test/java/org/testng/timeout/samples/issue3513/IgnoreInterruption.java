package org.testng.timeout.samples.issue3513;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Phaser;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Holds a method past a suite time-out, and swallows interruption. The test that runs the sample
 * decides when the hold ends, so the overrun lasts as long as the test needs rather than a fixed
 * time that a slow runner can use up.
 */
public final class IgnoreInterruption {

  /** Bounds a hold that the test never releases, so a broken test cannot wedge the fork. */
  private static final long MAX_HOLD_MILLIS = 30_000L;

  private static volatile CountDownLatch release = new CountDownLatch(1);

  /** Counts the holds in progress, so the test can wait until every one has returned. */
  private static final Phaser holders = new Phaser(1);

  private IgnoreInterruption() {}

  /** Starts a new run: holds that begin from now on wait for the next {@link #releaseAll}. */
  public static void arm() {
    release = new CountDownLatch(1);
  }

  /**
   * Ends every hold, then waits until each has returned.
   *
   * @param timeoutMillis how long to wait for the holds to return.
   * @throws TimeoutException if a hold is still in progress after {@code timeoutMillis}.
   */
  public static void releaseAll(long timeoutMillis) throws InterruptedException, TimeoutException {
    release.countDown();
    int phase = holders.arrive();
    holders.awaitAdvanceInterruptibly(phase, timeoutMillis, TimeUnit.MILLISECONDS);
  }

  static void hold() {
    holders.register();
    try {
      CountDownLatch latch = release;
      long end = System.currentTimeMillis() + MAX_HOLD_MILLIS;
      while (latch.getCount() > 0 && System.currentTimeMillis() < end) {
        try {
          latch.await(50, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
          // Keep going, as a method that ignores interruption does.
        }
      }
    } finally {
      holders.arriveAndDeregister();
    }
  }
}
