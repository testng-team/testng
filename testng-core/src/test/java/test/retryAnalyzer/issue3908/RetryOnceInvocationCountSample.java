package test.retryAnalyzer.issue3908;

import static org.assertj.core.api.Assertions.fail;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.Test;

public class RetryOnceInvocationCountSample {

  public static class OneRetry implements IRetryAnalyzer {
    private int calls;

    @Override
    public boolean retry(ITestResult result) {
      calls++;
      return calls == 1;
    }
  }

  public static final AtomicInteger runs = new AtomicInteger(0);

  @Test(retryAnalyzer = OneRetry.class, invocationCount = 3)
  public void t() {
    runs.incrementAndGet();
    fail("fails on each run");
  }
}
