package org.testng.util;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

/**
 * An {@link IRetryAnalyzer} that runs a test again up to a set number of times. The default is one
 * retry. A subclass decides in {@link #retryMethod(ITestResult)} whether to run the test again.
 *
 * <p>Each call to {@link #retry(ITestResult)} uses one count, also when {@code retryMethod} returns
 * false. When no count is left, {@code retry} returns false and does not call {@code retryMethod}.
 *
 * @author tocman@gmail.com (Jeremie Lenfant-Engelmann)
 */
public abstract class RetryAnalyzerCount implements IRetryAnalyzer {

  // One retry by default.
  AtomicInteger count = new AtomicInteger(1);

  /**
   * Sets the number of retries that are left.
   *
   * @param count the most times that {@link #retry(ITestResult)} calls {@link #retryMethod}
   */
  protected void setCount(int count) {
    this.count.set(count);
  }

  /**
   * Returns the number of retries that are left.
   *
   * @return the count that is left. Each call to {@link #retry(ITestResult)} lowers it by one, so
   *     it can drop below 0.
   */
  protected int getCount() {
    return this.count.get();
  }

  /**
   * Calls {@link #retryMethod(ITestResult)} while the count is above 0. Each call lowers the count
   * by one.
   *
   * @param result the result of the test
   * @return what {@code retryMethod} returns, or false when no count is left
   */
  @Override
  public boolean retry(ITestResult result) {
    if (count.getAndDecrement() > 0) {
      return retryMethod(result);
    }
    return false;
  }

  /**
   * Decides whether TestNG runs the test again. {@link #retry(ITestResult)} calls it only while the
   * count is above 0.
   *
   * @param result the result of the test
   * @return true to run the test again, false otherwise
   */
  public abstract boolean retryMethod(ITestResult result);
}
