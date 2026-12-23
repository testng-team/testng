package org.testng.issue2892.samples;

import org.jspecify.annotations.Nullable;
import org.testng.ITest;
import org.testng.annotations.Test;

public class UnnamedSample implements ITest {

  @Test
  public void passes() {}

  @Override
  public @Nullable String getTestName() {
    return null;
  }
}
