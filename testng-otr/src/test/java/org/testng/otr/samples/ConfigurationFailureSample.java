package org.testng.otr.samples;

import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/** A configuration method that fails, and two tests that TestNG skips because of it. */
public class ConfigurationFailureSample {

  @BeforeClass
  public void connect() {
    throw new IllegalStateException("no database");
  }

  @Test
  public void first() {}

  @Test
  public void second() {}
}
