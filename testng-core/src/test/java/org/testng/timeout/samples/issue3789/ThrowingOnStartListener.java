package org.testng.timeout.samples.issue3789;

import org.testng.ITestContext;
import org.testng.ITestListener;

/** Throws in {@code onStart} for the {@code <test>} named {@value #BAD}, and only for that one. */
public class ThrowingOnStartListener implements ITestListener {

  public static final String BAD = "bad";

  public final IllegalStateException failure =
      new IllegalStateException("onStart fails for <test> " + BAD);

  @Override
  public void onStart(ITestContext context) {
    if (BAD.equals(context.getName())) {
      throw failure;
    }
  }
}
