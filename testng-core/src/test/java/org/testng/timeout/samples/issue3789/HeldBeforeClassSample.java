package org.testng.timeout.samples.issue3789;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * Holds its {@code @BeforeClass} until the test releases it, and ignores interruption while it
 * waits, as a stuck connection does. A hold ends after 30 seconds at the latest.
 */
public class HeldBeforeClassSample {

  private static final long MAX_HOLD_MILLIS = 30_000L;

  public static volatile CountDownLatch release = new CountDownLatch(1);
  private static volatile Thread worker;

  /** Starts a new run with a fresh latch. */
  public static void arm() {
    release = new CountDownLatch(1);
    worker = null;
  }

  /**
   * Releases the hold and waits until the thread that ran it ends. TestNG has then done all its
   * work for the {@code @BeforeClass}, also the steps after it returned.
   *
   * @return {@code true} when the thread ended in time.
   */
  public static boolean releaseAndAwaitWorkerEnd(long millis) throws InterruptedException {
    release.countDown();
    Thread thread = worker;
    if (thread == null) {
      return false;
    }
    thread.join(millis);
    return !thread.isAlive();
  }

  @BeforeClass
  public void setUp() {
    CountDownLatch latch = release;
    worker = Thread.currentThread();
    long end = System.currentTimeMillis() + MAX_HOLD_MILLIS;
    while (latch.getCount() > 0 && System.currentTimeMillis() < end) {
      try {
        latch.await(50, TimeUnit.MILLISECONDS);
      } catch (InterruptedException ignored) {
        // Keep going, as a method that ignores interruption does.
      }
    }
  }

  @Test
  public void a() {}

  @Test
  public void b() {}
}
