package test.reports.issue3830;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;

public class HalfPassSample {
  private final AtomicInteger calls = new AtomicInteger();

  @Test(invocationCount = 2, successPercentage = 50)
  public void halfPass() {
    if (calls.incrementAndGet() == 1) {
      throw new AssertionError("first call fails");
    }
  }
}
