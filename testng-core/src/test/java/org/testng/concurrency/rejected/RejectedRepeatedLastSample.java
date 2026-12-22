package org.testng.concurrency.rejected;

import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeGroups;
import org.testng.annotations.Test;

/**
 * {@link #accepted()} opens the group and ends. The pool then rejects {@link #rejected()}, which
 * has two invocations and is the last method of the group.
 */
public class RejectedRepeatedLastSample {

  static final GroupCounters COUNTERS = new GroupCounters();

  @BeforeGroups("shared")
  public void beforeGroups() {
    COUNTERS.beforeGroups.incrementAndGet();
  }

  @Test(groups = "shared")
  public void accepted() {
    COUNTERS.events.add("accepted");
  }

  @Test(groups = "shared", invocationCount = 2, dependsOnMethods = "accepted")
  public void rejected() {}

  @AfterGroups("shared")
  public void afterGroups() {
    COUNTERS.afterGroups.incrementAndGet();
    COUNTERS.events.add("after-groups");
  }
}
