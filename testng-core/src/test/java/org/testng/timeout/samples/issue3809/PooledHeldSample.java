package org.testng.timeout.samples.issue3809;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/**
 * Each invocation ignores the interrupt until the test releases it. A hold ends after 30 s at the
 * latest, so a broken test cannot wedge the fork.
 */
public class PooledHeldSample {

  private static final long MAX_HOLD_MILLIS = 30_000L;

  public static volatile CountDownLatch release = new CountDownLatch(1);
  private static final Set<Thread> workers = ConcurrentHashMap.newKeySet();

  /** Starts a new run. */
  public static void arm() {
    release = new CountDownLatch(1);
    workers.clear();
  }

  /** Releases the held invocations, and waits until their threads end. */
  public static boolean releaseAndAwait(long millis) throws InterruptedException {
    release.countDown();
    long end = System.currentTimeMillis() + millis;
    for (Thread worker : workers) {
      worker.join(Math.max(1, end - System.currentTimeMillis()));
      if (worker.isAlive()) {
        return false;
      }
    }
    return true;
  }

  @Test(invocationCount = 4, threadPoolSize = 2, timeOut = 300)
  public void pooled() {
    hold();
  }

  /** Holds the current thread, and ignores the interrupt, until the test releases it. */
  public static void hold() {
    CountDownLatch latch = release;
    workers.add(Thread.currentThread());
    long end = System.currentTimeMillis() + MAX_HOLD_MILLIS;
    while (latch.getCount() > 0 && System.currentTimeMillis() < end) {
      try {
        latch.await(50, TimeUnit.MILLISECONDS);
      } catch (InterruptedException ignored) {
        // Keep going, as a method that ignores interruption does.
      }
    }
  }
}
