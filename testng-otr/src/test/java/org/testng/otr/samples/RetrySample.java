package org.testng.otr.samples;

import org.testng.annotations.Test;

/** One test that passes at its second attempt, and one that never passes. */
public class RetrySample {

  private boolean failed;

  @Test(retryAnalyzer = RetryOnce.class)
  public void neverPasses() {
    throw new AssertionError("always");
  }

  @Test(retryAnalyzer = RetryOnce.class)
  public void recovers() {
    if (!failed) {
      failed = true;
      throw new AssertionError("first attempt");
    }
  }
}
