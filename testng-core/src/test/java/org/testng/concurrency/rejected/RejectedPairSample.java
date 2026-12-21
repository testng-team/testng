package org.testng.concurrency.rejected;

import org.testng.annotations.Test;

/** With parallel classes, one worker runs both methods, so the pool rejects them together. */
public class RejectedPairSample {

  @Test
  public void first() {}

  @Test
  public void second() {}
}
