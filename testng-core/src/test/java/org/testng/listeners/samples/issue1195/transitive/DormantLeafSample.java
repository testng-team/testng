package org.testng.listeners.samples.issue1195.transitive;

import org.testng.annotations.Test;

/**
 * A class that {@link DormantMiddleSample} creates, whose test sits in the group that the run
 * leaves out, so no test of the whole chain is in the run.
 */
public class DormantLeafSample {

  @Test(groups = "issue1195-b")
  public void produced() {}
}
