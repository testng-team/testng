package org.testng.timeout.samples.issue3787;

import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/**
 * Its first method ignores the interruption until the test releases it. The two others are quick.
 */
public class HeldThenOthersSample extends HeldSample {

  @Test(priority = 2)
  public void quick() {}

  @Test(priority = 3)
  public void later() {}
}
