package x;

import org.testng.Assert;
import org.testng.annotations.Test;
import org.testng.asserts.SoftAssert;

public class AssertTest {
    @Test
    public void hard() {
        Assert.assertEquals("a".length(), 1);
    }

    @Test
    public void soft() {
        SoftAssert softly = new SoftAssert();
        softly.assertTrue("a".isBlank());
        softly.assertAll();
    }
}
