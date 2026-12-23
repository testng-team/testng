package org.testng.internal.reporters.samples;

import org.testng.annotations.Test;

public class FailingSample {

  @Test
  public void fails() {
    throw new IllegalStateException("expected failure");
  }
}
