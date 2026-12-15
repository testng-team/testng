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
  private static volatile Thread worker;

  /** Starts a new run with fresh latches. */
  public static void arm() {
    entered = new CountDownLatch(1);
    release = new CountDownLatch(1);
    returned = new CountDownLatch(1);
    worker = null;
  }

  /**
   * Waits until the thread that ran {@link #held()} ends. TestNG has then done all its work for the
   * held invocation, also the steps after the method returned.
   *
   * @return {@code true} when the thread ended in time.
   */
  public static boolean awaitWorkerEnd(long millis) throws InterruptedException {
    Thread thread = worker;
    if (thread == null) {
      return false;
    }
    thread.join(millis);
    return !thread.isAlive();
  }

  @Test
  public void held() {
    CountDownLatch latch = release;
    worker = Thread.currentThread();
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
