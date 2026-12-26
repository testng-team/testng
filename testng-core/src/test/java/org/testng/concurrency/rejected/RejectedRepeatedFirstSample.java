package org.testng.concurrency.rejected;

import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeGroups;
import org.testng.annotations.Test;

/**
 * The pool first rejects {@link #rejected()}, which has two invocations. Then {@link #accepted()}
 * runs, opens the group and is its last method.
 */
public class RejectedRepeatedFirstSample {

  static final GroupCounters COUNTERS = new GroupCounters();

  @BeforeGroups("shared")
  public void beforeGroups() {
    COUNTERS.beforeGroups.incrementAndGet();
  }

  @Test(groups = "shared", invocationCount = 2)
  public void rejected() {}

  @Test(groups = "shared", dependsOnMethods = "rejected", alwaysRun = true)
  public void accepted() {
    COUNTERS.events.add("accepted");
  }

  @AfterGroups("shared")
  public void afterGroups() {
    COUNTERS.afterGroups.incrementAndGet();
    COUNTERS.events.add("after-groups");
  }
}
