package org.testng.listeners.samples.issue1195;

import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.listeners.issue1195.InterceptorOfLeftOutClass;

/** A class that the run leaves out when only group {@code issue1195-a} is included. */
@Listeners(InterceptorOfLeftOutClass.class)
@Test(groups = "issue1195-b")
public class GroupBSample {

  public void b() {}
}
