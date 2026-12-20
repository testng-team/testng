package org.testng.reporters.samples.issue1830;

import org.testng.annotations.BeforeSuite;
import org.testng.annotations.Test;

/** Declares a disabled configuration method that {@link InheritingSample} inherits. */
public class DisabledSetUpSample {

  @BeforeSuite(enabled = false)
  public void setUp() {}

  @Test
  public void one() {}
}
