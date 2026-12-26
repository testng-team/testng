package org.testng.otr.samples;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Test;

/** Invocations of one method on a pool. The first one to run fails, and is retried. */
public class PooledRetrySample {

  private final AtomicInteger runs = new AtomicInteger();

  @Test(invocationCount = 8, threadPoolSize = 4, retryAnalyzer = RetryOnce.class)
  public void test() {
    if (runs.getAndIncrement() == 0) {
      throw new AssertionError("first run");
    }
  }
}
