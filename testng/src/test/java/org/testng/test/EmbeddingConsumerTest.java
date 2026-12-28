package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.test.ConsumerModules.Result;

/**
 * GITHUB-4076. A launcher that is not a command line, such as the one of an IDE, configures and
 * runs a {@code TestNG} object with public methods only. It needs {@code org.testng:testng}, but
 * not {@code testng-cli} and not a parser.
 *
 * <p>The launcher and its tests are the module {@code com.example.ide}. It runs in a child JVM, on
 * the class path and on the module path.
 */
public class EmbeddingConsumerTest {

  private static final String MODULE = "com.example.ide";
  private static final String LAUNCHER = MODULE + ".Launcher";
  private static final String OUTCOMES = MODULE + ".OutcomesTest";
  private static final String PARAMETER = MODULE + ".ParameterTest";

  private static final List<Path> JARS = ConsumerModules.jars("testng.embeddingPath");

  private ConsumerModules modules;

  @BeforeClass
  public void compileTheLauncher() throws Exception {
    modules = new ConsumerModules();
    Result compiled = modules.compile(JARS, MODULE);
    assertThat(compiled.exitCode()).as("javac:%n%s", compiled.output()).isZero();
  }

  @AfterClass(alwaysRun = true)
  public void deleteWorkFolder() throws IOException {
    modules.delete();
  }

  /**
   * These jars are the ones that this build gives to a project that depends on {@code testng}. The
   * task {@code verifyPublishedPomDependencies} checks the dependencies in the published POM.
   */
  @Test(description = "GITHUB-4076")
  public void testngBringsNoCommandLine() {
    assertThat(JARS)
        .extracting(jar -> jar.getFileName().toString())
        .anyMatch(name -> name.startsWith("testng-"))
        .noneMatch(name -> name.contains("cli") || name.contains("jcommander"));
  }

  @DataProvider
  public Object[][] selections() throws IOException {
    String suite =
        suite("selection.xml", OUTCOMES, "<include name=\"passes\"/><include name=\"skips\"/>");
    return new Object[][] {
      {
        List.of("classes=" + OUTCOMES),
        List.of(
            "PASSED OutcomesTest.passes[]",
            "FAILED OutcomesTest.fails[]",
            "SKIPPED OutcomesTest.skips[]",
            "PASSED OutcomesTest.rows[10]",
            "PASSED OutcomesTest.rows[20]",
            "PASSED OutcomesTest.rows[30]"),
        3
      },
      {
        List.of("methods=" + OUTCOMES + ".passes," + OUTCOMES + ".skips"),
        List.of("PASSED OutcomesTest.passes[]", "SKIPPED OutcomesTest.skips[]"),
        2
      },
      {
        List.of("suites=" + suite),
        List.of("PASSED OutcomesTest.passes[]", "SKIPPED OutcomesTest.skips[]"),
        2
      },
      {
        List.of("generated=" + PARAMETER + ".opens"),
        List.of("PASSED ParameterTest.opens[firefox]"),
        0
      },
      {
        List.of("classes=" + OUTCOMES, "groups=fast,slow", "excludedGroups=slow"),
        List.of("PASSED OutcomesTest.passes[]", "FAILED OutcomesTest.fails[]"),
        1
      },
    };
  }

  @Test(description = "GITHUB-4076", dataProvider = "selections")
  public void theLauncherSelectsTests(List<String> arguments, List<String> results, int status)
      throws Exception {
    String output = launch(arguments);

    assertThat(results(output)).as(output).containsExactlyInAnyOrderElementsOf(results);
    assertThat(output.lines()).as(output).contains("STATUS " + status);
  }

  /** The suite comes from a file, and the launcher changes it before the run. */
  @Test(description = "GITHUB-4076")
  public void theLauncherSelectsOneInvocation() throws Exception {
    String child = suite("invocation-child.xml", OUTCOMES, "<include name=\"rows\"/>");
    Path parent =
        Files.writeString(
            modules.work().resolve("invocation.xml"),
            "<suite name=\"parent\"><suite-files><suite-file path=\""
                + Path.of(child).getFileName()
                + "\"/></suite-files></suite>");

    String output = launch(List.of("suites=" + parent, "invocation=1"));

    assertThat(results(output)).as(output).containsExactly("PASSED OutcomesTest.rows[20]");
  }

  @Test(description = "GITHUB-4076")
  public void theListenersOfTheProjectRunWithTheOneOfTheLauncher() throws Exception {
    String output =
        launch(
            List.of("generated=" + PARAMETER + ".opens", "listener=" + MODULE + ".UserListener"));

    assertThat(output.lines()).as(output).containsOnlyOnce("USER LISTENER");
    assertThat(results(output)).as(output).containsExactly("PASSED ParameterTest.opens[firefox]");
  }

  @Test(description = "GITHUB-4076")
  public void theLauncherSetsTheOptionsOfTheRun() throws Exception {
    Path reports = modules.work().resolve("reports");

    String output = launch(List.of("classes=" + OUTCOMES, "threads=2", "reports=" + reports));

    assertThat(results(output)).as(output).hasSize(6);
    assertThat(reports.resolve("testng-results.xml"))
        .content()
        .contains("skipped=\"1\"", "failed=\"1\"", "passed=\"4\"");
    assertThat(reports.resolve("testng-failed.xml"))
        .content()
        .contains("parallel=\"methods\"", "thread-count=\"2\"");
  }

  @Test(description = "GITHUB-4076")
  public void theLauncherRunsMethodsAtTheSameTime() throws Exception {
    String output = launch(List.of("classes=" + MODULE + ".ParallelTest", "threads=2"));

    assertThat(results(output))
        .as(output)
        .containsExactlyInAnyOrder("PASSED ParallelTest.first[]", "PASSED ParallelTest.second[]");
  }

  @DataProvider
  public Object[][] failurePolicies() {
    String setup = "classes=" + MODULE + ".BrokenSetupTest";
    String failure = "CONFIGURATION FAILED BrokenSetupTest.failsOnce[]";
    String provider = "classes=" + MODULE + ".BrokenProviderTest";
    return new Object[][] {
      {
        List.of(setup),
        List.of(failure, "SKIPPED BrokenSetupTest.first[]", "SKIPPED BrokenSetupTest.second[]"),
        3
      },
      {
        List.of(setup, "configFailurePolicy=continue"),
        List.of(failure, "SKIPPED BrokenSetupTest.first[]", "PASSED BrokenSetupTest.second[]"),
        3
      },
      {List.of(provider), List.of("SKIPPED BrokenProviderTest.neverRuns[]"), 2},
      {
        List.of(provider, "brokenDataProvider=fail"),
        List.of("FAILED BrokenProviderTest.neverRuns[]"),
        1
      },
    };
  }

  @Test(description = "GITHUB-4076", dataProvider = "failurePolicies")
  public void theLauncherSetsTheFailurePolicies(
      List<String> arguments, List<String> results, int status) throws Exception {
    String output = launch(arguments);

    assertThat(results(output)).as(output).containsExactlyInAnyOrderElementsOf(results);
    assertThat(output.lines()).as(output).contains("STATUS " + status);
  }

  /** An IDE starts one JVM for each module of a project, with a suite file for each. */
  @Test(description = "GITHUB-4076")
  public void aJvmForEachSuiteGivesTheSameResultsAsOneJvm() throws Exception {
    String first = suite("first.xml", OUTCOMES, "<exclude name=\"skips\"/>");
    String second = suite("second.xml", PARAMETER, "<include name=\"notSelected\"/>");

    List<String> together = results(launch(List.of("suites=" + first + "," + second)));
    List<String> apart = new ArrayList<>(results(launch(List.of("suites=" + first))));
    apart.addAll(results(launch(List.of("suites=" + second))));

    assertThat(together).hasSize(6).containsExactlyInAnyOrderElementsOf(apart);
  }

  @DataProvider
  public Object[][] invalidLaunches() throws IOException {
    return new Object[][] {
      {List.of("suites=" + suite("unknown.xml", "not.Found", "")), "CANNOT RUN: ", "not.Found", 1},
      {List.of("suites=missing.xml"), "CANNOT RUN: ", "missing.xml", 1},
      {List.of(), "CONFIGURED", "STATUS", 8},
    };
  }

  /** The launcher gets an exception or a status, and it goes on. */
  @Test(description = "GITHUB-4076", dataProvider = "invalidLaunches")
  public void theLauncherGoesOnAfterARunThatCannotStart(
      List<String> arguments, String outcome, String detail, int status) throws Exception {
    String output = launch(arguments);

    assertThat(output).contains(outcome, detail);
    assertThat(output.lines()).as(output).contains("STATUS " + status);
    assertThat(results(output)).as(output).isEmpty();
  }

  @Test(description = "GITHUB-4076")
  public void theLauncherRunsOnTheModulePath() throws Exception {
    List<Path> modulePath = new ArrayList<>(JARS);
    modulePath.add(modules.classes(MODULE));

    String output =
        java(
            List.of(
                "--module-path",
                ConsumerModules.path(modulePath),
                "--module",
                MODULE + "/" + LAUNCHER,
                "generated=" + PARAMETER + ".opens"));

    assertThat(results(output)).as(output).containsExactly("PASSED ParameterTest.opens[firefox]");
  }

  private String suite(String name, String testClass, String methods) throws IOException {
    return Files.writeString(
            modules.work().resolve(name),
            ("<suite name=\"%s\"><test name=\"test\"><classes><class name=\"%s\"><methods>%s"
                    + "</methods></class></classes></test></suite>")
                .formatted(name, testClass, methods))
        .toString();
  }

  private String launch(List<String> arguments) throws Exception {
    String classPath = ConsumerModules.path(JARS) + File.pathSeparator + modules.classes(MODULE);
    return java(
        Stream.concat(Stream.of("-classpath", classPath, LAUNCHER), arguments.stream()).toList());
  }

  private String java(List<String> arguments) throws Exception {
    Result run = modules.java(Path.of(System.getProperty("java.home")), arguments);
    assertThat(run.exitCode()).as("the launcher:%n%s", run.output()).isZero();
    return run.output();
  }

  private static List<String> results(String output) {
    return output
        .lines()
        .filter(line -> line.startsWith("RESULT "))
        .map(line -> line.substring("RESULT ".length()))
        .toList();
  }
}
