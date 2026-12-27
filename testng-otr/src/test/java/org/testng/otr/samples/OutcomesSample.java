package org.testng.otr.samples;

import org.testng.SkipException;
import org.testng.annotations.Test;

/** A test for each way to end without a retry. */
public class OutcomesSample {

  @Test
  public void assertionFails() {
    throw new AssertionError("expected 3 but was 4");
  }

  @Test
  public void codeFails() {
    throw new IllegalStateException("no connection");
  }

  @Test(dependsOnMethods = "assertionFails")
  public void dependencyFails() {}

  @Test
  public void skipsItself() {
    throw new SkipException("no license on this machine");
  }

  @Test(expectedExceptions = IllegalArgumentException.class)
  public void throwsTheExpectedException() {
    throw new IllegalArgumentException("a negative quantity");
  }
}
