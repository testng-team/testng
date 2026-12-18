package org.testng.invocationcount.samples;

import org.testng.annotations.Test;

public class PooledFailedInvocationCountGlobal {

  @Test(invocationCount = 4, threadPoolSize = 2)
  public void pooled() {
    throw new RuntimeException("fails");
  }
}
