package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195.InterceptorInheritedFromLeftOutBase;

/** A class that the run leaves out, and whose listener its subclass inherits. */
@Listeners(InterceptorInheritedFromLeftOutBase.class)
public class BaseSample {

  @Test(groups = "issue1195-b")
  public void baseOnly() {}
}
