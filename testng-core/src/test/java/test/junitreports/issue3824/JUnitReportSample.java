package test.junitreports.issue3824;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;

/** Samples for GITHUB-3824. */
public class JUnitReportSample {

  public static class OnlyDisabled {

    @Test(enabled = false)
    public void off() {}
  }

  public static class Percent {

    private final AtomicInteger calls = new AtomicInteger();

    @Test(invocationCount = 2, successPercentage = 50)
    public void halfPass() {
      if (calls.incrementAndGet() == 1) {
        throw new AssertionError("first call fails");
      }
    }
  }

  public static class AllPercent {

    @Test(invocationCount = 2, successPercentage = 0)
    public void alwaysFails() {
      throw new AssertionError("always fails");
    }
  }
}
