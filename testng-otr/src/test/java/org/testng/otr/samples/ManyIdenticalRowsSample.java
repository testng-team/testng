package org.testng.otr.samples;

import java.util.stream.IntStream;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Many parallel rows with the same text. The row at index {@code i} needs {@code i % 3} retries.
 */
public class ManyIdenticalRowsSample {

  public static final int ROWS = 60;

  /** A row whose text is always the same. */
  public static final class Row {
    private int failuresLeft;

    private Row(int failuresLeft) {
      this.failuresLeft = failuresLeft;
    }

    @Override
    public String toString() {
      return "row";
    }
  }

  /** Retries each failure. */
  public static class Always implements IRetryAnalyzer {
    @Override
    public boolean retry(ITestResult result) {
      return true;
    }
  }

  @DataProvider(parallel = true)
  public Object[][] rows() {
    return IntStream.range(0, ROWS)
        .mapToObj(index -> new Object[] {new Row(index % 3)})
        .toArray(Object[][]::new);
  }

  @Test(dataProvider = "rows", retryAnalyzer = Always.class)
  public void test(Row row) {
    if (row.failuresLeft-- > 0) {
      throw new AssertionError("a retry follows");
    }
  }
}
