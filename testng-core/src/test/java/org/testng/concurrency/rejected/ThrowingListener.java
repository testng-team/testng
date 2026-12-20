package org.testng.concurrency.rejected;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;
import org.testng.ITestListener;
import org.testng.ITestResult;

/**
 * Throws from one listener call for the method {@code first}. With {@link
 * Call#SAME_EXCEPTION_FROM_START_AND_SKIPPED}, it throws one exception instance for the method that
 * TestNG reports first, from both calls.
 */
public class ThrowingListener implements ITestListener {

  enum Call {
    ON_TEST_START,
    ON_TEST_SKIPPED,
    ON_TEST_SKIPPED_WITH_ASSERTION_ERROR,
    SAME_EXCEPTION_FROM_START_AND_SKIPPED
  }

  private final RuntimeException shared = new IllegalStateException("thrown twice on purpose");

  private final Call call;
  private final List<String> skipped = new CopyOnWriteArrayList<>();
  private volatile @Nullable String reportedFirst;

  ThrowingListener(Call call) {
    this.call = call;
  }

  @Override
  public void onTestStart(ITestResult result) {
    if (call == Call.ON_TEST_START && isFirst(result)) {
      throw new IllegalStateException("onTestStart throws on purpose");
    }
    if (call == Call.SAME_EXCEPTION_FROM_START_AND_SKIPPED) {
      if (reportedFirst == null) {
        reportedFirst = result.getMethod().getMethodName();
      }
      if (result.getMethod().getMethodName().equals(reportedFirst)) {
        throw shared;
      }
    }
  }

  @Override
  public void onTestSkipped(ITestResult result) {
    String name = result.getMethod().getMethodName();
    skipped.add(name);
    if (call == Call.SAME_EXCEPTION_FROM_START_AND_SKIPPED) {
      if (name.equals(reportedFirst)) {
        throw shared;
      }
      return;
    }
    if (!isFirst(result)) {
      return;
    }
    if (call == Call.ON_TEST_SKIPPED) {
      throw new IllegalStateException("onTestSkipped throws on purpose");
    }
    if (call == Call.ON_TEST_SKIPPED_WITH_ASSERTION_ERROR) {
      throw new AssertionError("onTestSkipped fails on purpose");
    }
  }

  /** Returns the names of the methods for which onTestSkipped was called. */
  List<String> skipped() {
    return List.copyOf(skipped);
  }

  private static boolean isFirst(ITestResult result) {
    return result.getMethod().getMethodName().equals("first");
  }
}
