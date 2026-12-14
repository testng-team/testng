package org.testng.invocationcount.samples;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;

/**
 * Methods whose first call fails and is retried, with or without a time-out. The listener and the
 * retry analyzer record the invocation count that they see.
 */
public class ObservedInvocationCountSample implements IInvokedMethodListener {

  /** What the listener and the retry analyzer saw, in order. */
  public static final List<String> SEEN = new CopyOnWriteArrayList<>();

  public static void reset() {
    SEEN.clear();
  }

  @Override
  public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
    if (method.isTestMethod()) {
      SEEN.add("before " + method.getTestMethod().getCurrentInvocationCount());
    }
  }

  @Override
  public void afterInvocation(IInvokedMethod method, ITestResult testResult) {
    if (method.isTestMethod()) {
      SEEN.add("after " + method.getTestMethod().getCurrentInvocationCount());
    }
  }

  /** Retries a failed call once, and records the count it sees. */
  public static class RecordingRetry implements IRetryAnalyzer {
    private boolean retried;

    @Override
    public boolean retry(ITestResult result) {
      SEEN.add("retry " + result.getMethod().getCurrentInvocationCount());
      if (retried) {
        return false;
      }
      retried = true;
      return true;
    }
  }

  @Listeners(ObservedInvocationCountSample.class)
  public static class WithoutTimeOut {
    private boolean failed;

    @Test(invocationCount = 2, retryAnalyzer = RecordingRetry.class)
    public void f() {
      if (!failed) {
        failed = true;
        throw new IllegalStateException("first call");
      }
    }
  }

  @Listeners(ObservedInvocationCountSample.class)
  public static class WithTimeOut {
    private boolean failed;

    @Test(invocationCount = 2, timeOut = 10_000, retryAnalyzer = RecordingRetry.class)
    public void f() {
      if (!failed) {
        failed = true;
        throw new IllegalStateException("first call");
      }
    }
  }

  @Listeners(ObservedInvocationCountSample.class)
  public static class WithInvocationTimeOut {
    private boolean failed;

    @Test(invocationCount = 2, invocationTimeOut = 10_000, retryAnalyzer = RecordingRetry.class)
    public void f() {
      if (!failed) {
        failed = true;
        throw new IllegalStateException("first call");
      }
    }
  }
}
