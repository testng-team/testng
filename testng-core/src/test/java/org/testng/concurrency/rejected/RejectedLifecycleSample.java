package org.testng.concurrency.rejected;

import java.util.concurrent.atomic.AtomicBoolean;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/** A rejected method must not keep class teardown or group completion from running. */
public class RejectedLifecycleSample {

  private static final AtomicBoolean afterClassRan = new AtomicBoolean();
  private static final AtomicBoolean afterGroupsRan = new AtomicBoolean();

  public static void reset() {
    afterClassRan.set(false);
    afterGroupsRan.set(false);
  }

  public static boolean afterClassRan() {
    return afterClassRan.get();
  }

  public static boolean afterGroupsRan() {
    return afterGroupsRan.get();
  }

  @BeforeClass
  public void beforeClass() {}

  @AfterClass
  public void afterClass() {
    afterClassRan.set(true);
  }

  @Test(groups = "rejected-group")
  public void rejected() {}

  @Test
  public void accepted() {}

  @AfterGroups(groups = "rejected-group")
  public void afterGroup() {
    afterGroupsRan.set(true);
  }
}
