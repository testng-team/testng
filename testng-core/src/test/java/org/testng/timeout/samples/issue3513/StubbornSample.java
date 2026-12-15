package org.testng.timeout.samples.issue3513;

import org.testng.annotations.Test;

/**
 * Ignores interruption and overruns the suite time-out. The method declares no time-out of its own,
 * so only the suite bound can cut the {@code <test>} short.
 */
public class StubbornSample {

  @Test
  public void stubborn() {
    IgnoreInterruption.hold();
  }
}
