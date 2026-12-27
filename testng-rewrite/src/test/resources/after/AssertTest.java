package x;

import org.assertj.core.api.SoftAssertions;
import org.testng.annotations.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class AssertTest {
    @Test
    public void hard() {
        assertThat("a".length()).isEqualTo(1);
    }

    @Test
    public void soft() {
        SoftAssertions softly = new SoftAssertions();
        softly.assertThat("a".isBlank()).isTrue();
        softly.assertAll();
    }
}
