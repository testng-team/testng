package org.testng.timeout.samples.issue3787;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/** Its {@code @BeforeMethod} ignores the interruption until the test releases it. */
public class HeldBeforeMethodSample {

  @BeforeMethod
  public void setUp() {
    new HeldSample().held();
  }

  @Test
  public void test() {}
}
