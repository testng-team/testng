package com.example.ide;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class BrokenProviderTest {

  @DataProvider
  public Object[][] broken() {
    throw new IllegalStateException("expected");
  }

  @Test(dataProvider = "broken")
  public void neverRuns(int number) {}
}
