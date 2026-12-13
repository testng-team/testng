package org.testng.dependent.samples;

import org.testng.annotations.Test;

public class SharedPreparationSample {
  @Test(groups = "prepare")
  public void shared() {
    throw new AssertionError("Shared preparation failed");
  }
}
