package org.testng.timeout.samples.issue3836;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/**
 * Holds the methods of the nested classes past their time-out, and ignores interruption, until the
 * test releases them. The hold is bounded, so a broken run cannot leave a thread behind for good.
 */
public final class StubbornTimedSample {

  private static final long MAX_HOLD_MILLIS = 30_000L;

  private static volatile CountDownLatch release = new CountDownLatch(1);
  private static final Set<Thread> threads = ConcurrentHashMap.newKeySet();

  private StubbornTimedSample() {}

  public static void reset() {
    release = new CountDownLatch(1);
    threads.clear();
  }

  public static void release() {
    release.countDown();
  }

  /** Returns the threads that ran a method of this sample since the last {@link #reset()}. */
  public static Collection<Thread> threads() {
    return Set.copyOf(threads);
  }

  static void holdIgnoringInterruption() {
    threads.add(Thread.currentThread());
    long end = System.currentTimeMillis() + MAX_HOLD_MILLIS;
    CountDownLatch latch = release;
    while (latch.getCount() > 0 && System.currentTimeMillis() < end) {
      try {
        latch.await(50, TimeUnit.MILLISECONDS);
      } catch (InterruptedException ignored) {
        // Keep running, as a method that ignores interruption does.
      }
    }
  }

  /** A method with a time-out, which runs on the graph worker under {@code parallel="methods"}. */
  public static class Single {
    @Test(timeOut = 200)
    public void stubborn() {
      holdIgnoringInterruption();
    }
  }

  /** A method whose invocations run on a pool of their own. */
  public static class Pooled {
    @Test(timeOut = 200, threadPoolSize = 2, invocationCount = 2)
    public void stubborn() {
      holdIgnoringInterruption();
    }
  }
}
