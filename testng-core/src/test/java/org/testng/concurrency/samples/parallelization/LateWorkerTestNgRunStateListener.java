package org.testng.concurrency.samples.parallelization;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.ITestResult;

/**
 * A {@link TestNgRunStateListener} that starts one worker late.
 *
 * <p>The listener holds the start of one test method before it logs the start event. This
 * reproduces the CI runners of GITHUB-3306, where the thread scheduler started one worker of the
 * first wave more than 800 ms after the others.
 */
public class LateWorkerTestNgRunStateListener extends TestNgRunStateListener {

  private final AtomicInteger starts = new AtomicInteger();
  private final int lateStart;
  private final long delayMillis;

  /**
   * @param lateStart the number of the start to hold, from 1
   * @param delayMillis the time to hold it, longer than the body of a sample method
   */
  public LateWorkerTestNgRunStateListener(int lateStart, long delayMillis) {
    this.lateStart = lateStart;
    this.delayMillis = delayMillis;
  }

  @Override
  public void onTestStart(ITestResult result) {
    if (starts.incrementAndGet() == lateStart) {
      try {
        TimeUnit.MILLISECONDS.sleep(delayMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("Interrupted while holding a late worker", e);
      }
    }
    super.onTestStart(result);
  }
}
