package org.testng.timeout.samples.issue3809;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.annotations.Test;

/**
 * The first invocation fails at once, then its {@link HoldTheFailure} listener holds it past the
 * time-out of the pool. So its failure reaches the count after the time-out reported the
 * invocation. The second invocation passes. The method allows 50% failures.
 */
public class PooledFailedThenHeldSample {

  public static final AtomicInteger calls = new AtomicInteger();

  @Test(invocationCount = 2, threadPoolSize = 2, timeOut = 300, successPercentage = 50)
  public void pooled() {
    if (calls.incrementAndGet() == 1) {
      throw new AssertionError("fails, then its listener holds it");
    }
  }

  /** Holds the invocation that failed, after its test method returned. */
  public static class HoldTheFailure implements IInvokedMethodListener {

    @Override
    public void afterInvocation(IInvokedMethod method, ITestResult testResult) {
      if (method.isTestMethod() && testResult.getThrowable() instanceof AssertionError) {
        PooledHeldSample.hold();
      }
    }
  }
}
