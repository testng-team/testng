package testng.osgi.consumer;

import org.testng.Assert;
import org.testng.asserts.SoftAssert;

/**
 * Uses the assertions and nothing else of TestNG, as a bundle relying on testng-asserts alone
 * would. Loaded from the standalone consumer bundle, whose manifest names only the assertion half
 * of {@code org.testng}.
 */
public class AssertionsOnlyConsumer implements Runnable {

  @Override
  public void run() {
    Assert.assertEquals("a" + "b", "ab");
    SoftAssert soft = new SoftAssert();
    soft.assertTrue(true);
    soft.assertAll();
  }
}
