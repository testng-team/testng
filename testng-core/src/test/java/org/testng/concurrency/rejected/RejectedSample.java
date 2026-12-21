package org.testng.concurrency.rejected;

import org.testng.annotations.Test;

/** The pool of {@link RejectedWorkerTest} rejects the worker of {@link #upstream()}. */
public class RejectedSample {

  @Test
  public void upstream() {}

  @Test(dependsOnMethods = "upstream")
  public void dependent() {}

  @Test
  public void independent() {}
}
