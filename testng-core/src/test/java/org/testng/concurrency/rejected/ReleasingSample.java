package org.testng.concurrency.rejected;

import org.testng.annotations.Test;

/** Releases the {@code @BeforeClass} method of {@link LockedBeforeClassSample}. */
public class ReleasingSample {

  @Test(priority = 2)
  public void release() {
    LockedBeforeClassSample.releasingRan();
  }
}
