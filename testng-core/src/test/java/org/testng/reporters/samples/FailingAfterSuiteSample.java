package org.testng.reporters.samples;

import org.testng.annotations.AfterSuite;
import org.testng.annotations.Test;

/** A test class whose {@code @AfterSuite} method fails. */
public class FailingAfterSuiteSample {

  @Test
  public void aTest() {}

  @AfterSuite
  public void tearDownSuite() {
    throw new IllegalStateException("tearDownSuite failed");
  }
}
