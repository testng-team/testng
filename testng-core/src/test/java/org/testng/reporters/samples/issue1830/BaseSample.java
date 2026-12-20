package org.testng.reporters.samples.issue1830;

import org.testng.annotations.Test;

/** Declares the test methods that {@link ChildSample} inherits. */
public class BaseSample {

  @Test(groups = "windows")
  public void a() {}

  @Test
  public void b() {}

  @Test(enabled = false)
  public void c() {}
}
