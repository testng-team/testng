package org.testng.listeners.samples.issue4034;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class FailingConfigurationSample {
  @BeforeMethod
  public void fails() {
    throw new AssertionError();
  }

  @BeforeMethod(dependsOnMethods = "fails")
  public void isSkipped() {}

  @Test
  public void test() {}
}
