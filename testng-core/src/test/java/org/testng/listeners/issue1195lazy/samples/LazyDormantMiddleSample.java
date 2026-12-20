package org.testng.listeners.issue1195lazy.samples;

import org.testng.annotations.Factory;
import org.testng.annotations.Lazy;
import org.testng.annotations.Test;

/**
 * A lazy product whose test sits in the group that the run leaves out, so no test of the
 * whole chain is in the run.
 */
public class LazyDormantMiddleSample {

  @Factory(lazy = Lazy.TRUE)
  public LazyDormantMiddleSample() {}

  @Test(groups = "issue1195-b")
  public void produced() {}
}

