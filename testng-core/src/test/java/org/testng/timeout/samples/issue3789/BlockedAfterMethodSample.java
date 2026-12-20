package org.testng.timeout.samples.issue3789;

import java.util.concurrent.TimeUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

/**
 * Its only test passes, then its {@code @AfterMethod} blocks past the suite time-out. It ignores
 * interrupts, and gives up after 30 seconds so that a lost run still ends.
 */
public class BlockedAfterMethodSample {

  @Test
  public void passes() {}

  @AfterMethod
  public void blocks() {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    while (System.nanoTime() < deadline) {
      try {
        Thread.sleep(100);
      } catch (InterruptedException ignored) {
        // Blocks past the time-out whatever TestNG does.
      }
    }
  }
}
