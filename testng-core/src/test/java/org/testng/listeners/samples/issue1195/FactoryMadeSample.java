package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Test;

/** A class of the included group that {@link FactorySample} creates. */
public class FactoryMadeSample {

  @Test(groups = "issue1195-a")
  public void made() {}
}
