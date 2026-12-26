package org.testng.otr.samples;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.testng.ITestResult;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Two parallel rows that no text tells apart. The second row fails, is retried, and passes while
 * the first row still runs. The latches make the order of the events the same in each run.
 */
public class IdenticalRowsSample {

  /** A row whose text is always the same. */
  public static final class Row {
    private final int index;
    private int attempts;

    private Row(int index) {
      this.index = index;
    }

    @Override
    public String toString() {
      return "row";
    }
  }

  private final CountDownLatch firstRowRuns = new CountDownLatch(1);
  private final CountDownLatch secondRowEnded = new CountDownLatch(1);

  @DataProvider(parallel = true)
  public Object[][] rows() {
    return new Object[][] {{new Row(0)}, {new Row(1)}};
  }

  @BeforeMethod
  public void startInOrder(Object[] parameters) throws InterruptedException {
    if (((Row) parameters[0]).index == 1) {
      await(firstRowRuns);
    }
  }

  @Test(dataProvider = "rows", retryAnalyzer = RetryOnce.class)
  public void test(Row row) throws InterruptedException {
    if (row.index == 0) {
      firstRowRuns.countDown();
      await(secondRowEnded);
    } else if (row.attempts++ == 0) {
      throw new AssertionError("first attempt");
    }
  }

  @AfterMethod
  public void endInOrder(ITestResult result) {
    if (((Row) result.getParameters()[0]).index == 1 && result.isSuccess()) {
      secondRowEnded.countDown();
    }
  }

  private static void await(CountDownLatch latch) throws InterruptedException {
    if (!latch.await(30, TimeUnit.SECONDS)) {
      throw new IllegalStateException("The other row did not come");
    }
  }
}
