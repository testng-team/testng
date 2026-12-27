package org.testng.otr.samples;

import org.testng.annotations.Test;

/** Stops the JVM in the middle of the run. Run it in a child JVM. */
public class HaltSample {

  @Test
  public void first() {}

  @Test(dependsOnMethods = "first")
  public void halts() {
    Runtime.getRuntime().halt(3);
  }
}
