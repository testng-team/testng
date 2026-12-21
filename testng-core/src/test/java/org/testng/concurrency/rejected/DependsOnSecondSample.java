package org.testng.concurrency.rejected;

import org.testng.annotations.Test;

public class DependsOnSecondSample {

  @Test(dependsOnMethods = "org.testng.concurrency.rejected.RejectedPairSample.second")
  public void dependent() {}
}
