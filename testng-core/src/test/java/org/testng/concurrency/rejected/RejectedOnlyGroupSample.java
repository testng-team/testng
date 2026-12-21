package org.testng.concurrency.rejected;

import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeGroups;
import org.testng.annotations.Test;

/** The pool rejects {@link #rejected()}, the only method of its group. */
public class RejectedOnlyGroupSample {

  static final GroupCounters COUNTERS = new GroupCounters();

  @BeforeGroups("lonely")
  public void beforeGroups() {
    COUNTERS.beforeGroups.incrementAndGet();
  }

  @Test(groups = "lonely")
  public void rejected() {}

  @Test
  public void accepted() {}

  @AfterGroups("lonely")
  public void afterGroups() {
    COUNTERS.afterGroups.incrementAndGet();
  }
}
