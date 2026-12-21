package org.testng.concurrency.rejected;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/** A rejected method must not keep class teardown or group completion from running. */
public class RejectedLifecycleSample {

  private static final AtomicInteger afterClassRuns = new AtomicInteger();
  private static final AtomicInteger afterGroupsRuns = new AtomicInteger();

  public static void reset() {
    afterClassRuns.set(0);
    afterGroupsRuns.set(0);
  }

  public static int afterClassRuns() {
    return afterClassRuns.get();
  }

  public static int afterGroupsRuns() {
    return afterGroupsRuns.get();
  }

  @BeforeClass
  public void beforeClass() {}

  @AfterClass
  public void afterClass() {
    afterClassRuns.incrementAndGet();
  }

  @Test(groups = "rejected-group")
  public void rejected() {}

  @Test
  public void accepted() {}

  @AfterGroups(groups = "rejected-group")
  public void afterGroup() {
    afterGroupsRuns.incrementAndGet();
  }
}
