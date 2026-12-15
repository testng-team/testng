package org.testng.factory.samples.issue3808;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

/**
 * A {@code @Factory} makes two instances of the outer class. The inner class holds a test of its
 * own, so TestNG has to give its constructor an instance of the outer class.
 */
public class OuterFactorySample {

  public static final List<String> RUNS = new CopyOnWriteArrayList<>();

  private final int n;

  @Factory(dataProvider = "numbers")
  public OuterFactorySample(int n) {
    this.n = n;
  }

  @DataProvider
  public static Object[][] numbers() {
    return new Object[][] {{1}, {2}};
  }

  @Test
  public void outer() {
    RUNS.add("outer " + n);
  }

  public class Inner {

    @Test
    public void inner() {
      RUNS.add("inner " + n);
    }
  }
}
