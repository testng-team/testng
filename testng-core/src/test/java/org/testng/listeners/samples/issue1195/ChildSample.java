package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Test;

/** A class of the included group that extends {@link BaseSample}. */
public class ChildSample extends BaseSample {

  @Test(groups = "issue1195-a")
  public void child() {}
}
