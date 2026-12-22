package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.testng.annotations.Test;

/** The README names the oldest supported Java for users. This test keeps it equal to the build. */
public class ReadmeJavaVersionTest {

  /** The tests of a module run in its directory. */
  private static final Path ROOT = Path.of("..");

  @Test(description = "GITHUB-3652")
  public void readmeNamesTheTargetJavaVersion() throws IOException {
    Properties properties = new Properties();
    try (Reader reader = Files.newBufferedReader(ROOT.resolve("gradle.properties"))) {
      properties.load(reader);
    }
    String major = properties.getProperty("testng.version").replaceFirst("\\..*", "");
    String java = properties.getProperty("targetJavaVersion");

    assertThat(ROOT.resolve("README.md"))
        .content()
        .contains("**TestNG " + major + " requires Java " + java + " or higher**");
  }
}
