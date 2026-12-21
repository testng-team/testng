package org.testng.concurrency.rejected;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;

/** A lazy {@code @Factory} whose only test method is in a group. The pool rejects it. */
public class LazyGroupedFactorySample {

  static final List<Integer> CONSTRUCTED = new CopyOnWriteArrayList<>();

  @Factory(dataProvider = "ids", lazy = Lazy.TRUE)
  public LazyGroupedFactorySample(int id) {
    CONSTRUCTED.add(id);
  }

  @DataProvider
  public static Object[][] ids() {
    return new Object[][] {{1}, {2}};
  }

  @Test(groups = "lazy")
  public void rejected() {}
}
