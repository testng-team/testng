package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.tools.ToolProvider;
import org.opentest4j.reporting.tooling.core.converter.DefaultConverter;
import org.testng.TestNG;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.otr.samples.HaltSample;
import org.testng.otr.samples.PassSample;
import org.testng.otr.samples.RetrySample;
import org.xml.sax.SAXParseException;

/** The ways to start the listener that need a JVM of their own. */
public class ChildJvmTest {

  /** Runs the classes that the arguments name. Only the system properties set up the listener. */
  public static final class Main {
    public static void main(String[] args) throws ClassNotFoundException {
      TestNG testng = new TestNG(false);
      List<Class<?>> classes = new ArrayList<>();
      for (String name : args) {
        classes.add(Class.forName(name));
      }
      testng.setTestClasses(classes.toArray(new Class<?>[0]));
      testng.addListener(new OpenTestReportListener());
      testng.run();
      System.exit(testng.getStatus());
    }
  }

  private Path folder = Path.of("");
  private Path file = folder;

  @BeforeMethod
  public void createFolder() throws Exception {
    folder = Files.createTempDirectory("testng-otr");
    file = folder.resolve("report.xml");
  }

  @Test
  public void theSystemPropertyNamesTheFile() throws Exception {
    assertThat(run("-Dtestng.otr.file=" + file, PassSample.class)).isZero();

    assertThat(Report.read(file, 0).node("passes").status()).isEqualTo("SUCCESSFUL");
  }

  @Test
  public void theFileHasADefaultPlace() throws Exception {
    assertThat(run("-Dunused=true", PassSample.class)).isZero();

    Report.read(folder.resolve("test-output/open-test-report.xml"), 0);
  }

  @Test
  public void anErrorIsLoggedOnceAndTheExitCodeIsThatOfTheTests() throws Exception {
    Files.createDirectory(file);

    assertThat(run("-Dtestng.otr.file=" + file, PassSample.class)).isZero();

    assertThat(Files.readString(folder.resolve("child.log")))
        .containsOnlyOnce("TestNG cannot write the Open Test Reporting file " + file);
  }

  /**
   * The writer sends each event to the file at once. So a JVM that stops leaves all the events
   * until then. But the root element stays open, and no official tool reads such a file.
   */
  @Test
  public void aJvmThatStopsLeavesTheEventsUntilThen() throws Exception {
    assertThat(run("-Dtestng.otr.file=" + file, HaltSample.class)).isEqualTo(3);

    String events = Files.readString(file);
    assertThat(events).contains("name=\"first\"", "name=\"halts\"", "status=\"SUCCESSFUL\"");
    assertThat(events).doesNotContain("</e:events>");
    assertThatThrownBy(() -> Report.validate(file)).hasRootCauseInstanceOf(SAXParseException.class);
    Path hierarchy = folder.resolve("hierarchy.xml");
    assertThatThrownBy(() -> new DefaultConverter().convert(file, hierarchy))
        .isInstanceOf(Exception.class);

    // Closing the root is enough for the validator. The nodes that never ended show the crash.
    Files.writeString(file, events + "</e:events>");
    Report.assertValid(file);
    assertThat(events.split("<e:started ", -1)).hasSize(6);
    assertThat(events.split("<e:finished ", -1)).hasSize(2);
  }

  /**
   * A limit of the API. In this mode each result has a new copy of its method, so nothing links the
   * attempts. The report says so, and does not say that each attempt is a test without a retry.
   */
  @Test
  public void memoryFriendlyModeHasNoKnownHistory() throws Exception {
    run("-Dtestng.memory.friendly=true", RetrySample.class);

    Report report = Report.read(folder.resolve("test-output/open-test-report.xml"), 1);
    assertThat(report.invocations())
        .hasSize(4)
        .extracting(
            Report.Node::name,
            Report.Node::status,
            node -> node.outcome("history"),
            node -> node.outcome("attempts"),
            node -> node.outcome("recovered"))
        .containsExactlyInAnyOrder(
            tuple("neverPasses", null, "UNAVAILABLE", null, null),
            tuple("neverPasses", "FAILED", "UNAVAILABLE", null, null),
            tuple("recovers", null, "UNAVAILABLE", null, null),
            tuple("recovers", "SUCCESSFUL", "UNAVAILABLE", null, null));
  }

  /** The consumer names only {@code org.testng.otr}, and gets TestNG and the writer with it. */
  @Test
  public void theModulePathWorks() throws Exception {
    String jars = System.getProperty("testng.otr.jars");
    Path sources = Path.of(ChildJvmTest.class.getResource("/modules").toURI());
    ByteArrayOutputStream log = new ByteArrayOutputStream();
    int compiled =
        ToolProvider.getSystemJavaCompiler()
            .run(
                null,
                log,
                log,
                "-d",
                folder.toString(),
                "--module-path",
                jars,
                "--module-source-path",
                sources.toString(),
                "--module",
                "otr.consumer");
    assertThat(compiled).as("%s", log).isZero();

    int exitCode =
        java(
            List.of(
                "--module-path",
                jars + File.pathSeparator + folder.resolve("otr.consumer"),
                "--module",
                "otr.consumer/otr.consumer.Main",
                file.toString()));

    assertThat(exitCode).isZero();
    assertThat(Report.read(file, 0).node("passes").status()).isEqualTo("SUCCESSFUL");
  }

  private int run(String option, Class<?> sample) throws Exception {
    return java(
        List.of(
            "-cp",
            System.getProperty("java.class.path"),
            option,
            Main.class.getName(),
            sample.getName()));
  }

  private int java(List<String> arguments) throws Exception {
    Path java = Path.of(System.getProperty("java.home"), "bin", "java");
    Path log = folder.resolve("child.log");
    Process process =
        new ProcessBuilder(Stream.concat(Stream.of(java.toString()), arguments.stream()).toList())
            .directory(folder.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile())
            .start();
    boolean ended = process.waitFor(2, TimeUnit.MINUTES);
    process.destroyForcibly();
    assertThat(ended).as("%s", Files.readString(log)).isTrue();
    assertThat(process.exitValue()).as("%s", Files.readString(log)).isIn(0, 1, 3);
    return process.exitValue();
  }
}
