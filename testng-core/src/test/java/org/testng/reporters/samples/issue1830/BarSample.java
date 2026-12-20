package org.testng.reporters.samples.issue1830;

import org.testng.annotations.Test;

/** Has a method with the same name as the left-out method of {@link FooSample}, in no group. */
public class BarSample {

  @Test
  public void a() {}
}
