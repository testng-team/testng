package org.testng.listeners.samples;

import org.testng.annotations.Test;

/**
 * A failing test for {@code ExecutionListenerTest}. It lives in the samples package, not as a
 * nested class of the test, so the outer suite does not discover and run it itself.
 */
public class FailingExecutionListenerSampleTest {
  @Test
  public void fails() {
    throw new AssertionError("expected failure");
  }
}
