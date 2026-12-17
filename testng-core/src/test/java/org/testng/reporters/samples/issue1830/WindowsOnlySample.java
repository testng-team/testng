package org.testng.reporters.samples.issue1830;

import org.testng.annotations.Test;

/** Has no test method that runs when the run leaves out the {@code windows} group. */
public class WindowsOnlySample {

  @Test(groups = "windows")
  public void a() {}

  @Test(enabled = false)
  public void c() {}
}
