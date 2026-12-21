package org.testng.concurrency.rejected;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * The {@code @BeforeClass} method holds the lock of the instance until a method of {@link
 * ReleasingSample} runs. The pool rejects {@link #rejectedBehindTheLock()} in between, and that
 * method of the same instance must not keep the pool from getting the worker of {@link
 * ReleasingSample}.
 */
public class LockedBeforeClassSample {

  private static volatile CountDownLatch beforeClassEntered = new CountDownLatch(1);
  private static volatile CountDownLatch releasingRan = new CountDownLatch(1);
  private static final AtomicInteger afterClassRuns = new AtomicInteger();

  public static void reset() {
    beforeClassEntered = new CountDownLatch(1);
    releasingRan = new CountDownLatch(1);
    afterClassRuns.set(0);
  }

  public static boolean awaitBeforeClassEntered() {
    try {
      return beforeClassEntered.await(10, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  static void releasingRan() {
    releasingRan.countDown();
  }

  public static int afterClassRuns() {
    return afterClassRuns.get();
  }

  @BeforeClass
  public void waitForTheReleasingClass() throws InterruptedException {
    beforeClassEntered.countDown();
    if (!releasingRan.await(10, TimeUnit.SECONDS)) {
      throw new IllegalStateException("the worker of ReleasingSample was never submitted");
    }
  }

  @Test(priority = 0)
  public void holder() {}

  @Test(priority = 1)
  public void rejectedBehindTheLock() {}

  @AfterClass
  public void afterClass() {
    afterClassRuns.incrementAndGet();
  }
}
