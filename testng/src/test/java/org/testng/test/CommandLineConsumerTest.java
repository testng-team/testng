package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-2736. Uses the command line classes from the published jars, on the class path that a
 * build resolves for {@code org.testng:testng-cli}.
 */
public class CommandLineConsumerTest {

  private static final String CONVERTER = "org.testng.cli.jcommander.Converter";

  private static final String RUNNER = "org.testng.cli.jcommander.JCommanderCliRunner";

  private Path work;

  @BeforeClass
  public void createSuiteFile() throws Exception {
    work = Files.createTempDirectory("command-line-consumer");
    Files.writeString(
        work.resolve("suite.xml"),
        "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.0.dtd\">"
            + "<suite name=\"converted\"><test name=\"kept\"><classes>"
            + "<class name=\"example.NotOnTheClasspath\"/></classes></test></suite>");
  }

  @AfterClass(alwaysRun = true)
  public void deleteWorkDirectory() throws Exception {
    try (Stream<Path> paths = Files.walk(work)) {
      for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
        Files.delete(path);
      }
    }
  }

  /** {@code MissingJCommanderTest} covers a runner that is there but fails to load. */
  @Test(description = "GITHUB-2736")
  public void withoutTheCliArtifactTheMessageNamesIt() throws Exception {
    String testngOnly =
        Arrays.stream(property("testng.modulePath").split(File.pathSeparator, -1))
            .filter(jar -> !new File(jar).getName().matches("(testng-cli|jcommander)-.*"))
            .collect(Collectors.joining(File.pathSeparator));

    Result result = java(testngOnly, "org.testng.TestNG", "suite.xml");

    assertThat(result.exitCode).as(result.output).isEqualTo(1);
    assertThat(result.output)
        .contains("Add the org.testng:testng-cli dependency")
        .doesNotContain("Exception in thread");
  }

  @Test(description = "GITHUB-2736")
  public void withoutTheYamlArtifactTheMessageNamesIt() throws Exception {
    Files.writeString(work.resolve("unread.yaml"), "name: unread\n");

    Result result = java(property("testng.modulePath"), RUNNER, "unread.yaml");

    assertThat(result.exitCode).as(result.output).isNotZero();
    assertThat(result.output).contains("Add the org.testng:testng-yaml dependency");
  }

  @Test(description = "GITHUB-2736")
  public void theConverterNeedsTheYamlArtifact() throws Exception {
    Result result = java(property("testng.modulePath"), CONVERTER, "-d", "without", "suite.xml");

    assertThat(result.exitCode).as(result.output).isEqualTo(1);
    assertThat(result.output).contains("NoClassDefFoundError: org/testng/yaml/Yaml");
  }

  @Test(description = "GITHUB-2736")
  public void theConverterWorksOnceTheConsumerAddsTheYamlArtifact() throws Exception {
    String classPath =
        property("testng.modulePath") + File.pathSeparator + property("testng.yamlPath");

    Result toYaml = java(classPath, CONVERTER, "-d", "yaml", "suite.xml");
    assertThat(toYaml.exitCode).as(toYaml.output).isZero();
    assertThat(work.resolve("yaml/suite.yaml")).content().contains("example.NotOnTheClasspath");

    Result toXml = java(classPath, CONVERTER, "-d", "xml", "yaml/suite.yaml");
    assertThat(toXml.exitCode).as(toXml.output).isZero();
    assertThat(work.resolve("xml/suite.xml")).content().contains("example.NotOnTheClasspath");
  }

  private Result java(String classPath, String mainClass, String... arguments) throws Exception {
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(List.of("-classpath", classPath, mainClass));
    command.addAll(List.of(arguments));
    // The output goes to a file, so a child that hangs cannot block a read.
    Path log = Files.createTempFile(work, "child", ".log");
    Process process =
        new ProcessBuilder(command)
            .directory(work.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile())
            .start();
    if (!process.waitFor(2, TimeUnit.MINUTES)) {
      process.destroyForcibly().waitFor(30, TimeUnit.SECONDS);
      throw new AssertionError("The child JVM did not finish:\n" + Files.readString(log));
    }
    return new Result(process.exitValue(), Files.readString(log));
  }

  private static String property(String name) {
    return Objects.requireNonNull(System.getProperty(name), "the build passes " + name);
  }

  private record Result(int exitCode, String output) {}
}
