package com.example.ide;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class BrokenSetupTest {

  private static int calls;

  @BeforeMethod
  public void failsOnce() {
    if (calls++ == 0) {
      throw new IllegalStateException("expected");
    }
  }

  @Test
  public void first() {}

  @Test
  public void second() {}
}
