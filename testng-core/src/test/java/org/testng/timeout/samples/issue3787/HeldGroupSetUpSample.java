package org.testng.timeout.samples.issue3787;

import org.testng.annotations.BeforeGroups;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/**
 * Its {@code @BeforeGroups} method has no time-out, and ignores the interruption until the test
 * releases it.
 */
public class HeldGroupSetUpSample {

  @BeforeGroups("g")
  public void setUpGroup() {
    new HeldSample().held();
  }

  @Test(groups = "g")
  public void a() {}
}
