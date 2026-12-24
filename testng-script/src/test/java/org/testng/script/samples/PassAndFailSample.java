package org.testng.script.samples;

import org.testng.annotations.Test;

public class PassAndFailSample {

  @Test(groups = "selected")
  public void passes() {}

  @Test(groups = "selected")
  public void fails() {
    throw new IllegalStateException("this test fails on purpose");
  }

  @Test
  public void notSelected() {}
}
