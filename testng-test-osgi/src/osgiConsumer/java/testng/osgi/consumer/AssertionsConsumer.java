package testng.osgi.consumer;

import org.testng.Assert;
import org.testng.AssertJUnit;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.asserts.SoftAssert;

/**
 * What an OSGi test bundle written for TestNG 7.12.0 touches: assertions from {@code org.testng}
 * and {@code org.testng.asserts}, next to core types of the same {@code org.testng} package.
 *
 * <p>Compiled against the released 7.12.0 jar and packaged twice by the build, once per manifest
 * style a consumer of 7.12.0 may have, neither of which may change in 7.13.0 (#3643). The class is
 * loaded through its own bundle, so only that manifest decides what it can see.
 */
public class AssertionsConsumer implements Runnable {

  @Test
  @Override
  public void run() {
    Assert.assertEquals(1 + 1, 2);
    boolean failed = false;
    try {
      Assert.assertEquals(1, 2);
    } catch (AssertionError expected) {
      failed = true;
    }
    if (!failed) {
      throw new IllegalStateException("Assert.assertEquals(1, 2) did not fail");
    }
    AssertJUnit.assertTrue(true);
    SoftAssert soft = new SoftAssert();
    soft.assertTrue(true);
    soft.assertAll();
    // Core types of the same package: they come from the TestNG half of org.testng.
    if (ITestResult.SUCCESS != 1) {
      throw new IllegalStateException("ITestResult.SUCCESS = " + ITestResult.SUCCESS);
    }
    new TestNG();
  }
}
