package test.retryAnalyzer.issue3916;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Four parallel rows of a method with no parameters. Every row fails, and the retry analyzer allows
 * one retry in all. The rows share one analyzer, so they run five times between them.
 *
 * <p>The analyzer constructor waits 200 ms. Without the wait, whether two rows create two analyzers
 * depends on the timing of the run. With it, every row fails before the first analyzer exists, so a
 * missing lock shows up on every run.
 */
public class ParallelRowsRetrySample {

  public static final AtomicInteger analyzersCreated = new AtomicInteger(0);
  public static final AtomicInteger invocations = new AtomicInteger(0);

  public static void reset() {
    analyzersCreated.set(0);
    invocations.set(0);
  }

  public static class OneRetry implements IRetryAnalyzer {
    private final AtomicInteger retriesLeft = new AtomicInteger(1);

    public OneRetry() {
      analyzersCreated.incrementAndGet();
      try {
        Thread.sleep(200);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }

    @Override
    public boolean retry(ITestResult result) {
      return retriesLeft.getAndDecrement() > 0;
    }
  }

  @DataProvider(parallel = true)
  public Object[][] rows() {
    return new Object[][] {{}, {}, {}, {}};
  }

  @Test(dataProvider = "rows", retryAnalyzer = OneRetry.class)
  public void alwaysFails() {
    invocations.incrementAndGet();
    throw new AssertionError("fails");
  }
}
