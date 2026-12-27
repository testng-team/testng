package org.testng.otr.samples;

import org.testng.annotations.CustomAttribute;
import org.testng.annotations.Test;

/** A test that passes at its first attempt, with all the metadata that TestNG lets a test give. */
public class PassSample {

  @Test(
      groups = {"checkout", "smoke"},
      description = "The total has the taxes",
      attributes = {
        @CustomAttribute(name = "requirement", values = "SHOP-12"),
        @CustomAttribute(
            name = "acceptance-criteria",
            values = {"SHOP-12/AC1", "SHOP-12/AC2"})
      })
  public void passes() {}
}
