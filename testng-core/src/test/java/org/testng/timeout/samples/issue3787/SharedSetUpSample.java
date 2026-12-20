package org.testng.timeout.samples.issue3787;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.timeout.samples.issue3789.HeldSample;

/**
 * Two runs of its {@code @BeforeMethod} overlap. The first one ends soon. The second one ignores
 * the interruption until the test releases it.
 */
public class SharedSetUpSample {

  private static final AtomicInteger CALLS = new AtomicInteger();

  public static void reset() {
    CALLS.set(0);
  }

  @BeforeMethod
  public void setUp() throws InterruptedException {
    if (CALLS.getAndIncrement() == 0) {
      Thread.sleep(200);
      return;
    }
    new HeldSample().held();
  }

  @Test
  public void a() {}

  @Test
  public void b() {}
}
