package com.example.ide;

import org.testng.SkipException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class OutcomesTest {

  @Test(groups = "fast")
  public void passes() {}

  @Test(groups = "fast")
  public void fails() {
    throw new AssertionError("expected");
  }

  @Test(groups = "slow")
  public void skips() {
    throw new SkipException("expected");
  }

  @DataProvider
  public Object[][] numbers() {
    return new Object[][] {{10}, {20}, {30}};
  }

  @Test(dataProvider = "numbers")
  public void rows(int number) {}
}
