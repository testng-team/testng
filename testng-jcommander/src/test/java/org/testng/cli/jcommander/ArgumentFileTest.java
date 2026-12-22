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
 * An argument file holds command line arguments, and {@code @} in front of its path tells
 * JCommander to read it. GITHUB-3301: these tests show what JCommander 3 accepts, because its rules
 * are different from those of JCommander 2.
 */
public class ArgumentFileTest {

  private final Path directory;

  public ArgumentFileTest() throws IOException {
    // Relative, because JCommander splits a suite file path at a space, and the temporary folder of
    // the system can have one.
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
  public void eachLineHoldsAnOptionWithItsValueOrASuiteFile() throws IOException {
    CliOptions cli = parse(argumentFile("command.txt", "-d test-output", "testng.xml"));

    assertThat(cli.outputDirectory).isEqualTo("test-output");
    assertThat(cli.suiteFiles).containsExactly("testng.xml");
  }

  /** JCommander 2 read three arguments here. */
  @Test
  public void theRestOfTheLineIsTheValueOfTheOption() throws IOException {
    CliOptions cli = parse(argumentFile("command.txt", "-d test-output testng.xml"));

    assertThat(cli.outputDirectory).isEqualTo("test-output testng.xml");
    assertThat(cli.suiteFiles).isEmpty();
  }

  /** Quotes are not needed, and JCommander keeps them in the value. */
  @Test
  public void aValueCanContainSpaces() throws IOException {
    CliOptions cli = parse(argumentFile("command.txt", "-d my output", "-suitename \"My suite\""));

    assertThat(cli.outputDirectory).isEqualTo("my output");
    assertThat(cli.suiteName).isEqualTo("\"My suite\"");
  }

  @Test
  public void emptyLinesAndCommentLinesAreIgnored() throws IOException {
    String file = argumentFile("command.txt", "# the groups", "", "-groups fast", "a.xml", "b.xml");

    CliOptions cli = parse(file);

    assertThat(cli.groups).isEqualTo("fast");
    assertThat(cli.suiteFiles).containsExactly("a.xml", "b.xml");
  }

  @Test
  public void aCommentAfterAnArgumentIsPartOfTheValue() throws IOException {
    CliOptions cli = parse(argumentFile("command.txt", "-groups fast # the groups"));

    assertThat(cli.groups).isEqualTo("fast # the groups");
  }

  @Test
  public void theFileMixesWithOtherArgumentsAndOtherFiles() throws IOException {
    String nested = argumentFile("nested.txt", "-threadcount 3", "b.xml");
    String file = argumentFile("command.txt", "-ignoreMissedTestNames", nested, "c.xml");

    CliOptions cli = parse("-verbose", "2", "a.xml", file, "d.xml");

    assertThat(cli.verbose).isEqualTo(2);
    assertThat(cli.threadCount).isEqualTo(3);
    assertThat(cli.ignoreMissedTestNames).isTrue();
    assertThat(cli.suiteFiles).containsExactly("a.xml", "b.xml", "c.xml", "d.xml");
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
    String file = argumentFile("converter.txt", "-d " + output, missing.toString());

    assertThatThrownBy(() -> Converter.main(new String[] {file}))
        .hasMessageContaining("missing.xml");
    assertThat(output).isDirectory();
  }
}
