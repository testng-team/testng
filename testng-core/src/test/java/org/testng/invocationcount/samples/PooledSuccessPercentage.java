package org.testng.invocationcount.samples;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

public class PooledSuccessPercentage {

  // Invocations wait in pairs, so the first two have both started (and passed the pooled-skip
  // guard) before either finishes. The first invocation to start fails and the others pass, so
  // exactly one failure is recorded however the pool schedules the invocations.
  private static final CyclicBarrier PAIRS = new CyclicBarrier(2);
  private static final AtomicInteger STARTED = new AtomicInteger();

  @BeforeClass
  public void reset() {
    STARTED.set(0);
  }

  // A successPercentage of 75 with four invocations tolerates one failure, so the tolerated
  // failure must not skip the invocations that have not started yet.
  @Test(
      invocationCount = 4,
      threadPoolSize = 2,
      skipFailedInvocations = true,
      successPercentage = 75)
  public void pooled() throws Exception {
    int invocation = STARTED.incrementAndGet();
    PAIRS.await(10, TimeUnit.SECONDS);
    if (invocation == 1) {
      throw new RuntimeException("fails within the success percentage");
    }
  }
}
