package org.testng.script.samples;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

/** Four instances that a factory creates. */
public class FactorySample {

  @Factory(dataProvider = "indices")
  public FactorySample(int index) {}

  @DataProvider(name = "indices")
  public static Object[][] indices() {
    return new Object[][] {{0}, {1}, {2}, {3}};
  }

  @Test
  public void test() {}
}
