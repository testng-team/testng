package org.testng.concurrency.rejected;

import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeGroups;

/** The setup and teardown of the group of {@link LazyMixedGroupMembersSample}, in another class. */
public class MixedGroupTeardownSample {

  @BeforeGroups("members")
  public void beforeGroups() {
    LazyMixedGroupFactorySample.EVENTS.add("shared before-groups");
  }

  @AfterGroups("members")
  public void afterGroups() {
    LazyMixedGroupFactorySample.EVENTS.add("shared after-groups");
  }
}
