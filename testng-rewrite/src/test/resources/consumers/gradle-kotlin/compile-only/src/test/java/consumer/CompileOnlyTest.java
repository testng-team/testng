package consumer;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.annotations.Test;

public class CompileOnlyTest {
    @Test
    public void theTestsCompileAndRun() {
        assertThat("TestNG").startsWith("Test");
    }
}
