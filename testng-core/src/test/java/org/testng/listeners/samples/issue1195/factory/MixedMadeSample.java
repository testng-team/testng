package org.testng.listeners.samples.issue1195.factory;

import org.testng.annotations.Test;

/** A class of the included group that {@link MixedSample} creates. */
public class MixedMadeSample {

  @Test(groups = "issue1195-a")
  public void produced() {}
}
