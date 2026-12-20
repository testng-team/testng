package org.testng.timeout.samples.issue3836;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;

/**
 * Holds the methods of the nested classes past their time-out, and ignores interruption, until the
 * test releases them. The hold is bounded, so a broken run cannot leave a thread behind for good.
 */
public final class StubbornTimedSample {

  private static final long MAX_HOLD_MILLIS = 30_000L;

  private static volatile CountDownLatch release = new CountDownLatch(1);
  private static volatile CountDownLatch entered = new CountDownLatch(1);
  private static final Set<Thread> threads = ConcurrentHashMap.newKeySet();
  private static final AtomicInteger running = new AtomicInteger();
  private static final AtomicInteger mostRunning = new AtomicInteger();

  private StubbornTimedSample() {}

  public static void reset() {
    release = new CountDownLatch(1);
    entered = new CountDownLatch(1);
    threads.clear();
    running.set(0);
    mostRunning.set(0);
  }

  /** Returns the largest number of method bodies that ran at the same time. */
  public static int mostRunningAtOnce() {
    return mostRunning.get();
  }

  /**
   * Waits until a method of this sample started.
   *
   * @return {@code true} when a method started before the time ran out.
   */
  public static boolean awaitEntry(long millis) throws InterruptedException {
    return entered.await(millis, TimeUnit.MILLISECONDS);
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
    mostRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
    entered.countDown();
    try {
      hold();
    } finally {
      running.decrementAndGet();
    }
  }

  private static void hold() {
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

  /** A method whose invocations run on a pool of their own, with a time-out for each one. */
  public static class Pooled {
    @Test(timeOut = 200, threadPoolSize = 2, invocationCount = 4)
    public void stubborn() {
      holdIgnoringInterruption();
    }
  }

  /** A method whose invocations run on a pool of their own, with one time-out for all of them. */
  public static class PooledWithInvocationTimeOut {
    @Test(invocationTimeOut = 300, threadPoolSize = 2, invocationCount = 4)
    public void stubborn() {
      holdIgnoringInterruption();
    }
  }
}
