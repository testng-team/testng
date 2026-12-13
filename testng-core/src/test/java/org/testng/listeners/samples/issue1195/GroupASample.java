package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Test;

/** A class of the included group. It carries no listener. */
public class GroupASample {

  @Test(groups = "issue1195-a")
  public void a() {}
}
