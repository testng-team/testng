package org.testng.invocationcount.samples.issue3785;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Classes for the tests of GITHUB-3785, which check the date of each call in {@code
 * ISuite.getAllInvokedMethods()}. In the classes that call a method more than once, one call after
 * the other, each test method waits for the clock to move. So no two calls of a method share a
 * date.
 */
public class InvocationDateSample {

  /** Returns when {@link System#currentTimeMillis()} is later than when the method started. */
  public static void waitForTheNextMillisecond() {
    long start = System.currentTimeMillis();
    while (System.currentTimeMillis() == start) {
      Thread.onSpinWait();
    }
  }

  /** The class of GITHUB-3785, with a {@code @BeforeMethod} that also runs three times. */
  public static class Repeated {
    @BeforeMethod
    public void setUp() {}

    @Test(invocationCount = 3)
    public void repeated() {
      waitForTheNextMillisecond();
    }
  }

  public static class DataDriven {
    @DataProvider(name = "rows")
    public Object[][] rows() {
      return new Object[][] {{1}, {2}, {3}};
    }

    @BeforeMethod
    public void setUp() {}

    @Test(dataProvider = "rows")
    public void dataDriven(int row) {
      waitForTheNextMillisecond();
    }
  }

  /**
   * The {@code @BeforeMethod} fails on its second call. So TestNG skips the second and the third
   * call of the test, and the third call of the {@code @BeforeMethod}.
   */
  public static class SetUpFailsOnTheSecondCall {
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeMethod
    public void setUp() {
      if (calls.incrementAndGet() == 2) {
        throw new IllegalStateException("The second call of setUp fails");
      }
    }

    @Test(invocationCount = 3)
    public void repeated() {
      waitForTheNextMillisecond();
    }
  }

  /** The three calls run at the same time, so two of them can share a date. */
  public static class RepeatedInAPool {
    @Test(invocationCount = 3, threadPoolSize = 3)
    public void repeated() {
      waitForTheNextMillisecond();
    }
  }

  /** Each method runs once. */
  public static class OneCall {
    @BeforeClass
    public void setUpClass() {}

    @Test
    public void once() {}
  }

  /** TestNG skips {@code skipped}, because the method that it depends on fails. */
  public static class DependsOnAFailure {
    @Test
    public void fails() {
      throw new IllegalStateException("This test fails");
    }

    @Test(dependsOnMethods = "fails")
    public void skipped() {}
  }
}
