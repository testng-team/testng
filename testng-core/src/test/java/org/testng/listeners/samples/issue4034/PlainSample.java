package org.testng.listeners.samples.issue4034;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class PlainSample {

  @BeforeMethod
  public void configuration() {}

  @DataProvider
  public Object[][] values() {
    return new Object[][] {{1}};
  }

  @Test(dataProvider = "values")
  public void test(int value) {}
}
