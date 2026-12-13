package org.testng.timeout.samples.issue1333;

import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/**
 * Overruns any time-out of a second or so, and declares none of its own, so that whatever bound it
 * ends up under is the one inherited from the XML -- or nothing at all.
 *
 * <p>It measures itself, from its own first instruction, rather than leaving the measure to the
 * {@code ITestResult}: the start of a result is stamped before the listeners and the time-out
 * executor run, so a runner that stalls there makes a method cut at its time-out read as one that
 * slept its full length (GITHUB-3779).
 */
public class SlowSample {

  /** Far beyond any bound the cases expect, so that only a time-out ends it before it passes. */
  public static final long SLEEP_MILLIS = 30_000L;

  private static volatile long interruptedAfterMillis = -1L;

  public static void reset() {
    interruptedAfterMillis = -1L;
  }

  /** How long {@code slow()} ran before it was interrupted, or -1 if nothing interrupted it. */
  public static long interruptedAfterMillis() {
    return interruptedAfterMillis;
  }

  @Test
  public void slow() throws InterruptedException {
    long start = System.nanoTime();
    try {
      Thread.sleep(SLEEP_MILLIS);
    } catch (InterruptedException e) {
      interruptedAfterMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
      throw e;
    }
  }
}
