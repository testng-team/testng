package org.testng.invocationcount.samples;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

// The data provider is named on the class, not on the method. Each pooled invocation runs every
// row, so a failure of one row must not skip the invocations that have not started yet.
@Test(dataProvider = "rows", dataProviderClass = PooledClassLevelDataProvider.Rows.class)
public class PooledClassLevelDataProvider {

  // Rows wait in pairs, so the first two invocations have both started (and passed the
  // pooled-skip guard) before either records a failure.
  private static final CyclicBarrier PAIRS = new CyclicBarrier(2);

  @Test(invocationCount = 4, threadPoolSize = 2, skipFailedInvocations = true)
  public void pooled(String row) throws Exception {
    PAIRS.await(10, TimeUnit.SECONDS);
    if ("fails".equals(row)) {
      throw new RuntimeException("fails");
    }
  }

  public static class Rows {

    @DataProvider(name = "rows")
    public static Object[][] rows() {
      return new Object[][] {{"fails"}, {"passes"}};
    }
  }
}
