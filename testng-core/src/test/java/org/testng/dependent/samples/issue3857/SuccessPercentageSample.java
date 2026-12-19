package org.testng.dependent.samples.issue3857;

import org.testng.annotations.Test;

/**
 * One invocation of each upstream method fails within its success percentage. The dependents must
 * be skipped, because such a result is not a success.
 */
public class SuccessPercentageSample {

  private int invocation = 0;
  private int groupInvocation = 0;

  @Test(invocationCount = 2, successPercentage = 50)
  public void upstream() {
    invocation++;
    if (invocation == 1) {
      throw new AssertionError("The first invocation fails");
    }
  }

  @Test(dependsOnMethods = "upstream")
  public void dependent() {}

  @Test(groups = "upstream", invocationCount = 2, successPercentage = 50)
  public void groupUpstream() {
    groupInvocation++;
    if (groupInvocation == 1) {
      throw new AssertionError("The first invocation fails");
    }
  }

  @Test(dependsOnGroups = "upstream")
  public void groupDependent() {}
}
