package org.testng.parameters.samples;

import org.testng.annotations.Parameters;
import org.testng.annotations.Test;

public class Issue3807Sample {

  private final int p;

  @Parameters("p")
  public Issue3807Sample(int p) {
    this.p = p;
  }

  @Test
  public void test() {
    if (p < 0) {
      throw new AssertionError("p = " + p);
    }
  }
}
