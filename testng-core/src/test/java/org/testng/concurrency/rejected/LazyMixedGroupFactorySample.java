package org.testng.concurrency.rejected;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.annotations.AfterGroups;
import org.testng.annotations.BeforeGroups;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;

/**
 * A lazy {@code @Factory} of two instances whose test method is in a group. The pool runs the
 * method of one instance, which opens the group, and rejects the method of the other.
 */
public class LazyMixedGroupFactorySample {

  static final List<String> EVENTS = new CopyOnWriteArrayList<>();

  private final int id;

  @Factory(dataProvider = "ids", lazy = Lazy.TRUE)
  public LazyMixedGroupFactorySample(int id) {
    this.id = id;
    EVENTS.add("constructed " + id);
  }

  @DataProvider
  public static Object[][] ids() {
    return new Object[][] {{1}, {2}};
  }

  @BeforeGroups("mixed")
  public void beforeGroups() {
    EVENTS.add("before-groups " + id);
  }

  static void reset() {
    EVENTS.clear();
  }

  @Test(groups = "mixed")
  public void t() {
    EVENTS.add("t " + id);
  }

  @AfterGroups("mixed")
  public void afterGroups() {
    EVENTS.add("after-groups " + id);
  }

  @Override
  public String toString() {
    return String.valueOf(id);
  }
}
