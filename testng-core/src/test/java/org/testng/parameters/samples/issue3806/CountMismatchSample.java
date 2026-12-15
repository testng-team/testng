package org.testng.parameters.samples.issue3806;

import org.testng.annotations.Parameters;
import org.testng.annotations.Test;

/** The {@code @Parameters} of the constructor names two parameters, the constructor takes one. */
public class CountMismatchSample {

  private final String name;

  @Parameters({"name", "extra"})
  public CountMismatchSample(String name) {
    this.name = name;
  }

  @Test
  public void test() {
    if (name.isEmpty()) {
      throw new AssertionError("name is empty");
    }
  }
}
