package org.testng.cli.jcommander;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.testng.annotations.Test;
import org.testng.cli.CliOptions;
import org.testng.cli.CliParseException;

/**
 * An argument file holds command line arguments, and {@code @} in front of its path tells TestNG to
 * read it. The documentation shows a file with several arguments on one line. JCommander 3 splits
 * such a line only once, so these tests pin what TestNG accepts.
 */
public class ArgumentFileTest {

  private final Path directory;

  public ArgumentFileTest() throws IOException {
    // Relative, because an argument file cannot hold a path with a space, and the temporary folder
    // of the system can have one.
    Path parent = Files.createDirectories(Path.of("build", "argument-files"));
    directory = Files.createTempDirectory(parent, "run-");
  }

  private static CliOptions parse(String... argv) {
    return new JCommanderCliRunner().parse(argv);
  }

  private String argumentFile(String name, String... lines) throws IOException {
    return "@" + Files.write(directory.resolve(name), List.of(lines));
  }

  /** The example of the TestNG documentation. */
  @Test
  public void oneLineHoldsSeveralArguments() throws IOException {
    CliOptions cli = parse(argumentFile("command.txt", "-d test-output testng.xml"));

    assertThat(cli.outputDirectory).isEqualTo("test-output");
    assertThat(cli.suiteFiles).containsExactly("testng.xml");
  }

  @Test
  public void blankLinesAndCommentsAreIgnored() throws IOException {
    String file = argumentFile("command.txt", "# the groups", "", "-groups fast", "a.xml", "b.xml");

    CliOptions cli = parse(file);

    assertThat(cli.groups).isEqualTo("fast");
    assertThat(cli.suiteFiles).containsExactly("a.xml", "b.xml");
  }

  @Test
  public void theFileMixesWithOtherArgumentsAndOtherFiles() throws IOException {
    String nested = argumentFile("nested.txt", "-threadcount 3 b.xml");
    String file = argumentFile("command.txt", "-ignoreMissedTestNames " + nested + " c.xml");

    CliOptions cli = parse("-verbose", "2", "a.xml", file, "d.xml");

    assertThat(cli.verbose).isEqualTo(2);
    assertThat(cli.threadCount).isEqualTo(3);
    assertThat(cli.ignoreMissedTestNames).isTrue();
    assertThat(cli.suiteFiles).containsExactly("a.xml", "b.xml", "c.xml", "d.xml");
  }

  /** The value of an option is not an argument file, even when it starts with {@code @}. */
  @Test
  public void theValueOfAnOptionIsNotAFile() {
    CliOptions cli = parse("-groups", "@smoke", "-alwaysrunlisteners", "false", "a.xml");

    assertThat(cli.groups).isEqualTo("@smoke");
    assertThat(cli.suiteFiles).containsExactly("a.xml");
  }

  /** JCommander accepts an option name in double quotes. */
  @Test
  public void theValueOfAQuotedOptionIsNotAFile() throws IOException {
    CliOptions cli = parse(argumentFile("quoted.txt", "\"-groups\"  @smoke a.xml"));

    assertThat(cli.groups).isEqualTo("@smoke");
    assertThat(cli.suiteFiles).containsExactly("a.xml");
  }

  /** Only {@code --} without quotes ends the options, so {@code -groups} still takes its value. */
  @Test
  public void aQuotedEndOfOptionsIsASuiteFile() {
    CliOptions cli = parse("\"--\"", "-groups", "@smoke", "a.xml");

    assertThat(cli.groups).isEqualTo("@smoke");
    assertThat(cli.suiteFiles).containsExactly("--", "a.xml");
  }

  @Test
  public void aMissingFileIsRejected() {
    assertThatThrownBy(() -> parse("@" + directory.resolve("missing.txt")))
        .isInstanceOf(CliParseException.class)
        .hasMessageContaining("missing.txt");
  }

  /**
   * The converter reads argument files the same way. It creates the output directory before it
   * reads the suite, so a missing suite is enough to see how it read the arguments.
   */
  @Test
  public void theConverterReadsArgumentFiles() throws IOException {
    Path output = directory.resolve("converted");
    Path missing = directory.resolve("missing.xml");
    String file = argumentFile("converter.txt", "-d " + output + " " + missing);

    assertThatThrownBy(() -> Converter.main(new String[] {file}))
        .hasMessageContaining("missing.xml");
    assertThat(output).isDirectory();
  }
}
