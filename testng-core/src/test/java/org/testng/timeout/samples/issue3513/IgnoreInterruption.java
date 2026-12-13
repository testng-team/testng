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

  /**
   * Starts a new run: holds that begin from now on wait for the next {@link #releaseAll}.
   *
   * @throws IllegalStateException if a hold of the previous run is still in progress: it would wait
   *     on this run's latch, so one test would end another's hold.
   */
  public static synchronized void arm() {
    int stale = holders.getRegisteredParties() - 1;
    if (stale != 0) {
      throw new IllegalStateException(stale + " hold(s) of the previous run still in progress");
    }
    release = new CountDownLatch(1);
  }

  /**
   * The phase that the test arrived at and still waits on, or {@code -1}. A retry after a timed-out
   * wait waits on it again rather than arriving twice, which would advance the phase while a hold
   * is still in progress.
   */
  private static int pendingPhase = -1;

  /**
   * Ends every hold, then waits until each has returned.
   *
   * @param timeoutMillis how long to wait for the holds to return.
   * @throws TimeoutException if a hold is still in progress after {@code timeoutMillis}.
   */
  public static synchronized void releaseAll(long timeoutMillis)
      throws InterruptedException, TimeoutException {
    release.countDown();
    if (pendingPhase < 0) {
      pendingPhase = holders.arrive();
    }
    holders.awaitAdvanceInterruptibly(pendingPhase, timeoutMillis, TimeUnit.MILLISECONDS);
    pendingPhase = -1;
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
