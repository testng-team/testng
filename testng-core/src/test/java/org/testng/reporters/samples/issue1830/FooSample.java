package org.testng.reporters.samples.issue1830;

import org.testng.annotations.Test;

/** The class of the report in GITHUB-1830: the run leaves out the {@code windows} group. */
public class FooSample {

  @Test(groups = "windows")
  public void a() {}

  @Test
  public void b() {}

  @Test(enabled = false)
  public void c() {}
}
