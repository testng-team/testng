package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * The file fragmentation levels that {@link XMLReporterConfig} takes. The XML reporters know only
 * the three {@code FF_LEVEL_*} values, and another value made them throw an {@code AssertionError}
 * from {@code TestNG.run()}.
 */
public class XMLReporterConfigTest {

  @Test(dataProvider = "knownLevels")
  public void takesAKnownFileFragmentationLevel(int level) {
    XMLReporterConfig config = new XMLReporterConfig();
    config.setFileFragmentationLevel(level);
    assertThat(config.getFileFragmentationLevel()).isEqualTo(level);
  }

  @Test(dataProvider = "unknownLevels")
  public void rejectsAnUnknownFileFragmentationLevel(int level) {
    XMLReporterConfig config = new XMLReporterConfig();
    assertThatThrownBy(() -> config.setFileFragmentationLevel(level))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("The file fragmentation level must be 1, 2 or 3, not " + level);
    assertThat(config.getFileFragmentationLevel()).isEqualTo(XMLReporterConfig.FF_LEVEL_NONE);
  }

  /**
   * The {@code -reporter} option sets the level through {@link IReporterConfig#setProperty}, which
   * logs the rejected value and keeps the default level.
   */
  @Test
  public void anUnknownLevelFromTheReporterOptionKeepsTheDefaultLevel() {
    XMLReporterConfig config = new XMLReporterConfig();
    config.setProperty("fileFragmentationLevel", "4");
    assertThat(config.getFileFragmentationLevel()).isEqualTo(XMLReporterConfig.FF_LEVEL_NONE);
  }

  @Test
  public void aKnownLevelFromTheReporterOptionIsSet() {
    XMLReporterConfig config = new XMLReporterConfig();
    config.setProperty("fileFragmentationLevel", "3");
    assertThat(config.getFileFragmentationLevel())
        .isEqualTo(XMLReporterConfig.FF_LEVEL_SUITE_RESULT);
  }

  @DataProvider
  public Object[][] knownLevels() {
    return new Object[][] {
      {XMLReporterConfig.FF_LEVEL_NONE},
      {XMLReporterConfig.FF_LEVEL_SUITE},
      {XMLReporterConfig.FF_LEVEL_SUITE_RESULT}
    };
  }

  @DataProvider
  public Object[][] unknownLevels() {
    return new Object[][] {{0}, {4}, {-1}};
  }
}
