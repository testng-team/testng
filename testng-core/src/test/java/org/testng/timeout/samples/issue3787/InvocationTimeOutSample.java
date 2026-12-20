package org.testng.timeout.samples.issue3787;

import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/** One timed call runs the three invocations of {@code repeat}, and gives one result. */
public class InvocationTimeOutSample extends HeldSample {

  @Test(invocationCount = 3, invocationTimeOut = 900)
  public void repeat() {}
}
