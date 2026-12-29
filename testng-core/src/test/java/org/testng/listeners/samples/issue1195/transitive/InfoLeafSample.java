package org.testng.listeners.samples.issue1195.transitive;

import org.testng.annotations.Test;

/** A class of the included group that {@link InfoMiddleSample} creates. */
public class InfoLeafSample {

  @Test(groups = "issue1195-a")
  public void produced() {}
}
