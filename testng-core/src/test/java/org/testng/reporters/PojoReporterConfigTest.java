package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.testng.IReporter;
import org.testng.annotations.Test;
import org.testng.internal.ReporterConfig;

/** The properties that the {@code -reporter} option sets on a reporter without its own config. */
public class PojoReporterConfigTest {

  /**
   * A property with a getter only has no write method. Setting it threw a {@code
   * NullPointerException}, so the run stopped before the first test.
   */
  @Test
  public void aReadOnlyPropertyIsSkippedAndTheNextOneIsSet() {
    SampleReporter reporter = new SampleReporter();
    new PojoReporterConfig(reporter)
        .setProperties(
            List.of(
                new ReporterConfig.Property("format", "xml"),
                new ReporterConfig.Property("title", "nightly")));
    assertThat(reporter.getFormat()).isEqualTo("html");
    assertThat(reporter.getTitle()).isEqualTo("nightly");
  }

  public static class SampleReporter implements IReporter {
    private String title = "";

    public String getFormat() {
      return "html";
    }

    public String getTitle() {
      return title;
    }

    public void setTitle(String title) {
      this.title = title;
    }
  }
}
