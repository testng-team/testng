package x;

import org.testng.annotations.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

public class StaticAssertTest {
    @Test
    public void test() {
        assertThat("a".length()).isEqualTo(1);
        if ("a".isEmpty()) {
            fail();
        }
    }
}
