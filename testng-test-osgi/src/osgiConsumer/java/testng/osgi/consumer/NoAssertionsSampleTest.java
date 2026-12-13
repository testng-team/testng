package testng.osgi.consumer;

import org.testng.annotations.Test;

/**
 * A test class that uses no TestNG assertion, so running it needs neither testng-asserts nor
 * AssertJ.
 */
public class NoAssertionsSampleTest {

  @Test
  public void passes() {
    if (1 + 1 != 2) {
      throw new IllegalStateException("arithmetic is broken");
    }
  }

  @Test
  public void fails() {
    throw new IllegalStateException("fails on purpose");
  }
}
