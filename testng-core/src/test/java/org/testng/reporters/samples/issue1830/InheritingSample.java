package org.testng.reporters.samples.issue1830;

import org.testng.annotations.Test;

/** Inherits the disabled configuration method of {@link DisabledSetUpSample}. */
public class InheritingSample extends DisabledSetUpSample {

  @Test
  public void two() {}
}
