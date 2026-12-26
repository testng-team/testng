package testng.osgi.consumer.asserts2;

import org.testng.annotations.Test;
import org.testng.asserts.Assert;
import org.testng.asserts.AssertJUnit;
import org.testng.asserts.SoftAssert;

/** A test class that uses the assertion classes of testng-asserts 2, all in one package. */
public class Asserts2SampleTest {

  @Test
  public void assertPasses() {
    Assert.assertEquals("a" + "b", "ab");
    AssertJUnit.assertTrue(true);
  }

  @Test
  public void softAssertPasses() {
    SoftAssert soft = new SoftAssert();
    soft.assertTrue(true);
    soft.assertAll();
  }

  @Test
  public void assertFails() {
    Assert.assertEquals(1, 2, "fails on purpose");
  }
}
