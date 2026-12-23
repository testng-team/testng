package org.testng.test.samples;

import org.testng.annotations.Test;

public class PassAndFailSample {

  @Test
  public void passes() {}

  @Test
  public void fails() {
    throw new IllegalStateException("expected failure");
  }
}
