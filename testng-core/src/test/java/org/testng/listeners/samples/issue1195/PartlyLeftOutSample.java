package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195.InterceptorOfPartlyLeftOutClass;

/** A class with one method in each group. The run keeps the class and leaves out one method. */
@Listeners(InterceptorOfPartlyLeftOutClass.class)
public class PartlyLeftOutSample {

  @Test(groups = "issue1195-a")
  public void included() {}

  @Test(groups = "issue1195-b")
  public void leftOut() {}
}
