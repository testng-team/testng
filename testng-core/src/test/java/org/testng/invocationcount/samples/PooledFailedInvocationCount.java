package org.testng.invocationcount.samples;

import org.testng.annotations.Test;

public class PooledFailedInvocationCount {

  @Test(invocationCount = 4, threadPoolSize = 2, skipFailedInvocations = true)
  public void pooled() {
    throw new RuntimeException("fails");
  }
}
