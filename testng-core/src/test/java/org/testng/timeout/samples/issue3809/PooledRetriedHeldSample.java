package org.testng.timeout.samples.issue3809;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.Test;

/**
 * The first attempt of each invocation fails at once. Its retry ignores the interrupt until the
 * test releases it, as in {@link PooledHeldSample}.
 */
public class PooledRetriedHeldSample {

  private static final Map<Thread, AtomicInteger> attempts = new ConcurrentHashMap<>();

  /** Starts a new run. */
  public static void arm() {
    PooledHeldSample.arm();
    attempts.clear();
  }

  @Test(invocationCount = 2, threadPoolSize = 2, timeOut = 300, retryAnalyzer = RetryOnce.class)
  public void pooled() {
    if (attempts.computeIfAbsent(Thread.currentThread(), t -> new AtomicInteger()).incrementAndGet()
        == 1) {
      throw new IllegalStateException("first attempt");
    }
    new PooledHeldSample().pooled();
  }

  /** Retries each invocation once. */
  public static class RetryOnce implements IRetryAnalyzer {
    private int count;

    @Override
    public boolean retry(ITestResult result) {
      return count++ < 1;
    }
  }
}
