package testng.osgi.consumer;

import org.testng.Assert;
import org.testng.AssertJUnit;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.testng.asserts.SoftAssert;

/**
 * A test class as a bundle written for TestNG 7.12.0 ships it: TestNG discovers its annotations and
 * runs it from the consumer bundle, the assertions come from {@code org.testng} and {@code
 * org.testng.asserts}.
 */
public class SampleTest {
  private int ready;

  @BeforeClass
  public void setUp() {
    ready = 1;
  }

  @Test
  public void assertPasses() {
    Assert.assertEquals(ready, 1);
    AssertJUnit.assertTrue(ready == 1);
  }

  @Test
  public void softAssertPasses() {
    SoftAssert soft = new SoftAssert();
    soft.assertEquals(ready, 1);
    soft.assertAll();
  }

  @Test
  public void assertFails() {
    Assert.assertEquals(ready, 2, "fails on purpose");
  }

  @Test(dependsOnMethods = "assertFails")
  public void skippedAfterFailure() {}
}
