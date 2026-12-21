package org.testng.concurrency.rejected;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;

/**
 * A lazy {@code @Factory} of two instances whose test method is in a group. The setup and teardown
 * of the group are in {@link MixedGroupTeardownSample}.
 */
public class LazyMixedGroupMembersSample {

  @Factory(dataProvider = "ids", lazy = Lazy.TRUE)
  public LazyMixedGroupMembersSample(int id) {
    LazyMixedGroupFactorySample.EVENTS.add("member " + id);
  }

  @DataProvider
  public static Object[][] ids() {
    return new Object[][] {{1}, {2}};
  }

  @Test(groups = "members")
  public void member() {}
}
