package org.testng.listeners.issue1195lazy.samples;

import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;

/**
 * A product that a factory returns in the {@link org.testng.IInstanceInfo} form, and that
 * declares a lazy constructor {@code @Factory}: the instances whose test runs do not exist
 * until the run creates them. Its test sits in the group that keeps the class that owns the
 * outer factory in the run.
 */
public class LazyInfoMiddleSample {

  @Factory(lazy = Lazy.TRUE)
  public LazyInfoMiddleSample() {}

  @Test(groups = "issue1195-a")
  public void produced() {}
}

