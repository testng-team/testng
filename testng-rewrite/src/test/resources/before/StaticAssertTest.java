package x;

import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.fail;

public class StaticAssertTest {
    @Test
    public void test() {
        assertEquals("a".length(), 1);
        if ("a".isEmpty()) {
            fail();
        }
    }
}
