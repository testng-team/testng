package org.testng.invocationcount.samples;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

public class PooledFailedInvocationCount {

  // Invocations wait in pairs, so the first two have both started (and passed the pooled-skip
  // guard) before either fails. Without this, one could fail before the other starts and the
  // counts would be one failure and three skips instead of two failures and two skips.
  private static final CyclicBarrier PAIRS = new CyclicBarrier(2);

  @Test(invocationCount = 4, threadPoolSize = 2, skipFailedInvocations = true)
  public void pooled() throws Exception {
    PAIRS.await(10, TimeUnit.SECONDS);
    throw new RuntimeException("fails");
  }
}
