package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-4066. Uses the published jars from a command line runner of another project, on the class
 * path that a build resolves for {@code org.testng:testng-cli}. That artifact has no parser.
 */
public class CommandLineConsumerTest {

  private static final String RUNNER = "com.example.cli.Runner";

  private static final String NO_SUITE =
      "class NoSuite { public static void main(String[] args) {"
          + " new org.testng.TestNG().run(); } }";

  private static final String EMBEDDED = "com.example.cli.Embedded";

  private Path work;

  @BeforeClass
  public void compileTheRunner() throws Exception {
    work = Files.createTempDirectory("command-line-consumer");
    ConsumerModules.compileRunnerForTheClassPath(property("testng.modulePath"), classes());
    ConsumerModules.compileForTheClassPath(
        property("testng.modulePath"),
        classes(),
        ConsumerModules.source("com.example.cli/com/example/cli/Embedded.java"));
  }

  @AfterClass(alwaysRun = true)
  public void deleteWorkDirectory() throws Exception {
    try (Stream<Path> paths = Files.walk(work)) {
      for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
        Files.delete(path);
      }
    }
  }

  @Test(description = "GITHUB-4066")
  public void theCommandLineArtifactBringsNoParser() {
    assertThat(property("testng.modulePath")).contains("testng-cli").doesNotContain("jcommander");
  }

  /** TestNG prints the usage text of the runner when it has nothing to run. */
  @Test(description = "GITHUB-4066")
  public void testngFindsTheRunner() throws Exception {
    compile(classes(), "NoSuite", NO_SUITE);

    Result result = java("NoSuite");

    assertThat(result.output).contains("USAGE FROM " + RUNNER);
  }

  /** The runner loads, but a class that only its usage text needs is missing. */
  @Test(description = "GITHUB-4066")
  public void aRunnerThatCannotPrintItsUsageDoesNotBreakTheCaller() throws Exception {
    Path broken = Files.createDirectories(work.resolve("broken"));
    compile(broken, "NoSuite", NO_SUITE);
    compile(
        broken,
        "BrokenUsage",
        "public class BrokenUsage implements org.testng.ITestNGCliRunner {"
            + " public org.testng.TestNG run(String[] args, org.testng.ITestListener listener) {"
            + " throw new UnsupportedOperationException(); }"
            + " public void usage() { throw new NoClassDefFoundError(\"parser/Usage\"); } }");
    Path services = Files.createDirectories(broken.resolve("META-INF/services"));
    Files.writeString(services.resolve("org.testng.ITestNGCliRunner"), "BrokenUsage\n");

    Result result = javaWith(broken, "NoSuite");

    assertThat(result.exitCode).as(result.output).isZero();
    assertThat(result.output)
        .contains("Detailed command line help requires")
        .doesNotContain("NoClassDefFoundError");
  }

  /** The configuration does not run the tests, and nothing ends the JVM. */
  @Test(description = "GITHUB-4076")
  public void aProgramConfiguresItsOwnTestngWithTheOptions() throws Exception {
    Result result = java(EMBEDDED, "class=" + EMBEDDED, "groups=fast");

    assertThat(result.exitCode).as(result.output).isZero();
    assertThat(result.output.lines().filter(line -> line.matches("(CONFIGURED|PASSED|STATUS).*")))
        .as(result.output)
        .containsExactly("CONFIGURED", "PASSED fast", "STATUS 0");
  }

  @Test(description = "GITHUB-4076")
  public void aProgramGetsAnExceptionForOptionsThatSelectNothing() throws Exception {
    Result result = java(EMBEDDED, "groups=fast");

    assertThat(result.exitCode).as(result.output).isZero();
    assertThat(result.output)
        .contains("REFUSED", "You need to specify at least one testng.xml")
        .doesNotContain("CONFIGURED");
  }

  @Test(description = "GITHUB-2736")
  public void withoutTheYamlArtifactTheMessageNamesIt() throws Exception {
    Files.writeString(work.resolve("unread.yaml"), "name: unread\n");

    Result result = java(RUNNER, "unread.yaml");

    assertThat(result.exitCode).as(result.output).isNotZero();
    assertThat(result.output).contains("Add the org.testng:testng-yaml dependency");
  }

  private Path classes() throws IOException {
    return Files.createDirectories(work.resolve("classes"));
  }

  private void compile(Path classes, String name, String code) throws IOException {
    Path source = Files.writeString(work.resolve(name + ".java"), code);
    ConsumerModules.compileForTheClassPath(property("testng.modulePath"), classes, source);
  }

  private Result java(String... arguments) throws Exception {
    return javaWith(classes(), arguments);
  }

  private Result javaWith(Path classes, String... arguments) throws Exception {
    String classPath = property("testng.modulePath") + File.pathSeparator + classes;
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(List.of("-classpath", classPath));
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
