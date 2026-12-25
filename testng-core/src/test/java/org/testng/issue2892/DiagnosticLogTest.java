package org.testng.issue2892;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.issue2892.samples.DiagnosticRun;
import org.testng.issue2892.samples.UnnamedSample;
import org.testng.xml.internal.Parser;
import test.TestHelper;

/**
 * TestNG logs its diagnostics, and also prints them for a user who has no SLF4J provider.
 *
 * <p>The provider of the test class path reads its configuration once per Java virtual machine
 * (JVM). So each run happens in a child JVM, which sends the log to a file of its own.
 */
public class DiagnosticLogTest {

  private static final String JUNIT =
      "Ability to run JUnit tests via TestNG was deprecated in v7.7.0 and is NOW being removed";
  private static final String THREAD_COUNT =
      "Parsing System property 'dataproviderthreadcount': java.lang.NumberFormatException";
  private static final String UNNAMED =
      "[org.testng.ITest] implementation on class ["
          + UnnamedSample.class.getName()
          + "] returned null. Defaulting to method name";
  private static final String PARAMETERS =
      "Missing one or more parameters that are being injected by the data provider.";
  private static final String NO_DTD =
      "couldn't find in classpath https://testng.org/testng-1.0.dtd";

  @DataProvider
  public Object[][] diagnostics() {
    return new Object[][] {
      {
        "reporter",
        "ERROR org.testng.TestNG - Reporter FailingReporter failed",
        "[TestNG] Reporter FailingReporter failed"
      },
      {
        "parameters",
        "WARN org.testng.internal.parameters.ParameterInjector - " + PARAMETERS,
        ":::WARNING:::\n" + PARAMETERS
      },
      {"unnamed", "WARN org.testng.internal.result.TestResult - " + UNNAMED, "Warning: " + UNNAMED},
      {"threadCount", "WARN org.testng.xml.XmlSuite - " + THREAD_COUNT, THREAD_COUNT},
      {"junit", "WARN org.testng.xml.TestNGContentHandler - " + JUNIT, JUNIT},
      {"dtd", "WARN org.testng.xml.TestNGContentHandler - " + NO_DTD, "WARNING: " + NO_DTD},
    };
  }

  @Test(dataProvider = "diagnostics", description = "GITHUB-2892")
  public void aDiagnosticIsLoggedAndPrinted(String scenario, String logged, String printed)
      throws Exception {
    Run run = run(scenario);
    assertThat(run.log).as("log").contains(logged);
    // The download message is the one diagnostic that goes to standard output.
    assertThat("dtd".equals(scenario) ? run.stdout : run.stderr).as("console").contains(printed);
  }

  @Test(description = "GITHUB-2892")
  public void theStackTraceOfAFailedReporterIsLoggedAndPrinted() throws Exception {
    Run run = run("reporter");
    String trace = "java.lang.IllegalStateException: the report is lost";
    String frame = "\tat " + DiagnosticRun.FailingReporter.class.getName() + ".generateReport(";
    assertThat(run.log).contains(trace, frame);
    assertThat(run.stderr).contains(trace, frame);
  }

  @Test(description = "GITHUB-2892")
  public void aFailedReporterIsPrintedWithoutAnSlf4jProvider() throws Exception {
    String classPath =
        classPathWithout(entry -> entry.getFileName().toString().startsWith("slf4j-simple"));
    TestHelper.ForkResult result =
        TestHelper.runTestNG(DiagnosticRun.class, classPath, List.of(), List.of("reporter"));
    assertThat(result.exitStatus).as("child exit status, stderr:%n%s", result.stderr).isZero();
    assertThat(result.stderr)
        .contains(
            "No SLF4J providers were found",
            "[TestNG] Reporter FailingReporter failed",
            "java.lang.IllegalStateException: the report is lost",
            "\tat " + DiagnosticRun.FailingReporter.class.getName() + ".generateReport(");
  }

  private static Run run(String scenario) throws Exception {
    // Without the directory that holds the DTD, TestNG has to download the DTD.
    String classPath =
        classPathWithout(
            entry -> "dtd".equals(scenario) && Files.exists(entry.resolve(Parser.TESTNG_DTD)));
    Path log = Files.createTempFile("issue2892", ".log");
    try {
      TestHelper.ForkResult result =
          TestHelper.runTestNG(
              DiagnosticRun.class,
              classPath,
              List.of(
                  "-Dorg.slf4j.simpleLogger.logFile=" + log,
                  "-Ddataproviderthreadcount=" + ("threadCount".equals(scenario) ? "many" : "")),
              List.of(scenario));
      assertThat(result.exitStatus).as("child exit status, stderr:%n%s", result.stderr).isZero();
      return new Run(Files.readString(log), result.stdout, result.stderr);
    } finally {
      Files.deleteIfExists(log);
    }
  }

  private static String classPathWithout(Predicate<Path> excluded) {
    return Pattern.compile(File.pathSeparator, Pattern.LITERAL)
        .splitAsStream(System.getProperty("java.class.path"))
        .filter(entry -> !excluded.test(Path.of(entry)))
        .collect(Collectors.joining(File.pathSeparator));
  }

  private record Run(String log, String stdout, String stderr) {}
}
