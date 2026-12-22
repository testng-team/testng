package org.testng.concurrency.rejected;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * A rejected method must not keep class teardown or group completion from running. {@link
 * #opener()} opens the class and the shared group. The pool then rejects or cancels {@link
 * #rejected()}. Then {@link #accepted()} runs and is the last method of both. So a teardown that
 * does not wait for it comes first in {@link #EVENTS}.
 */
public class RejectedLifecycleSample {

  static final List<String> EVENTS = new CopyOnWriteArrayList<>();

  private static final AtomicInteger afterClassRuns = new AtomicInteger();
  private static final AtomicInteger afterGroupsRuns = new AtomicInteger();

  public static void reset() {
    EVENTS.clear();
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
    EVENTS.add("after-class");
  }

  @Test(groups = "shared-group")
  public void opener() {}

  @Test(
      groups = {"rejected-group", "shared-group"},
      dependsOnMethods = "opener")
  public void rejected() {}

  @Test(groups = "shared-group", dependsOnMethods = "rejected", alwaysRun = true)
  public void accepted() {
    EVENTS.add("accepted");
  }

  @AfterGroups(groups = "shared-group")
  public void afterSharedGroup() {
    EVENTS.add("after-shared-group");
  }

  @AfterGroups(groups = "rejected-group")
  public void afterGroup() {
    afterGroupsRuns.incrementAndGet();
  }
}
