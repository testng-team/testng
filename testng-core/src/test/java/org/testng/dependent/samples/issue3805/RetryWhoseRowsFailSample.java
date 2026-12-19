package org.testng.dependent.samples.issue3805;

import java.util.Iterator;
import java.util.List;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.dependent.samples.issue2840.RetryOnce;

/**
 * Row 1 fails and is retried. The retry asks the data provider for its rows again, and reading them
 * fails, in {@code hasNext()} or in {@code next()}, so the retry ends in a skip that is not
 * retried. Row 2 passes.
 */
public abstract class RetryWhoseRowsFailSample {

  private final boolean inHasNext;
  private int calls;

  RetryWhoseRowsFailSample(boolean inHasNext) {
    this.inHasNext = inHasNext;
  }

  @DataProvider(cacheDataForTestRetries = false)
  public Iterator<Object[]> rows() {
    if (calls++ == 0) {
      return List.of(new Object[] {1}, new Object[] {2}).iterator();
    }
    return new Iterator<Object[]>() {
      @Override
      public boolean hasNext() {
        if (inHasNext) {
          throw new IllegalStateException("hasNext of the retry");
        }
        return true;
      }

      @Override
      public Object[] next() {
        throw new IllegalStateException("next of the retry");
      }
    };
  }

  @Test(dataProvider = "rows", groups = "upstream", retryAnalyzer = RetryOnce.class)
  public void upstream(int row) {
    if (row == 1) {
      throw new IllegalStateException("row 1 fails");
    }
  }

  @Test(dependsOnMethods = "upstream")
  public void dependent() {}

  @Test(dependsOnGroups = "upstream")
  public void groupDependent() {}

  /** Reading the rows of the retry fails in {@code hasNext()}. */
  public static class FailsInHasNext extends RetryWhoseRowsFailSample {
    public FailsInHasNext() {
      super(true);
    }
  }

  /** Reading the rows of the retry fails in {@code next()}. */
  public static class FailsInNext extends RetryWhoseRowsFailSample {
    public FailsInNext() {
      super(false);
    }
  }
}
