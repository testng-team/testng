package consumer;

import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.cli.CliConfigurer;
import org.testng.cli.CliOptions;

public class ConfigurerTest {
  @Test
  public void configuresARunWithoutAParser() {
    CliConfigurer.configure(new TestNG(), new CliOptions());
  }
}
