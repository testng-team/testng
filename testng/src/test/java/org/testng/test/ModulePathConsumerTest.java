package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * GITHUB-3771. A project on the module path that used 7.12.0 keeps its {@code module-info.java}
 * ({@code requires org.testng;}).
 *
 * <p>The consumer is a named module. The test compiles it against the jars that a build resolves
 * for {@code org.testng:testng-cli} and {@code org.testng:testng-yaml}: those jars, the published
 * {@code testng.jar} and their runtime dependencies. Then TestNG runs it in a child JVM, with every
 * one of those jars as a module. The consumer uses no TestNG assertion: testng-asserts also has
 * classes of {@code org.testng} and {@code org.testng.internal}, so on the module path it fails
 * both steps as a split package. GITHUB-3456 tracks the solution.
 *
 * <p>The script tests add the jars of {@code org.testng:testng-script} and a script engine
 * (GITHUB-3746).
 */
public class ModulePathConsumerTest {

  private static final String MODULE = "com.example.consumer";

  private static final String SCRIPT_SELECTION = "-Dtestng.script.selection.enabled=true";

  private Path work;

  @BeforeMethod
  public void createWorkFolder() throws IOException {
    work = Files.createTempDirectory("module-path-consumer");
  }

  /**
   * The assertion messages carry the compiler output and the child log, so nothing in the folder is
   * needed after a failure.
   */
  @AfterMethod(alwaysRun = true)
  public void deleteWorkFolder() throws IOException {
    deleteRecursively(work);
  }

  @Test(description = "GITHUB-3771")
  public void aNamedModuleRunsItsTestsAgainstThePublishedJars() throws Exception {
    ChildRun run =
        runConsumer(
            jars("testng.modulePath") + File.pathSeparator + jars("testng.yamlPath"),
            List.of(),
            List.of("-testclass", "com.example.consumer.ConsumerTest"));

    assertThat(run.exitCode()).as("TestNG on the module path:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /**
   * The JVM gets no {@code --add-modules} option, so it resolves only what the descriptors require.
   * An automatic {@code org.testng} module left SLF4J out, and the run stopped.
   */
  @Test(description = "GITHUB-3456")
  public void aNamedModuleStartsTestngWithoutAddingModules() throws Exception {
    ChildRun run =
        runConsumer(
            jars("testng.modulePath"), List.of("--module", MODULE + "/" + MODULE + ".Main"));

    assertThat(run.exitCode()).as("a module that calls TestNG:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("LISTENER IN " + MODULE)
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /** Both have the same public packages. The OSGi bundle also exports more internal ones. */
  @Test(description = "GITHUB-3456")
  public void theDescriptorExportsThePublicPackagesAndTwoInternalOnes() throws Exception {
    Path jar = Path.of(TestNG.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    ModuleDescriptor descriptor =
        ModuleFinder.of(jar).find("org.testng").orElseThrow().descriptor();
    String osgiExports;
    try (JarFile file = new JarFile(jar.toFile())) {
      osgiExports = file.getManifest().getMainAttributes().getValue("Export-Package");
    }
    List<String> expected =
        new ArrayList<>(
            Stream.of(osgiExports.split(",")).filter(name -> !name.contains("internal")).toList());
    expected.add("org.testng.internal");
    expected.add("org.testng.internal.annotations");

    assertThat(descriptor.isAutomatic()).as("%s has a module descriptor", jar).isFalse();
    assertThat(descriptor.exports())
        .filteredOn(export -> !export.isQualified())
        .extracting(ModuleDescriptor.Exports::source)
        .containsExactlyInAnyOrderElementsOf(expected);
    assertThat(descriptor.exports())
        .filteredOn(ModuleDescriptor.Exports::isQualified)
        .extracting(Object::toString)
        .containsExactly("org.testng.xml.internal to [org.testng.cli]");
  }

  @Test(description = "GITHUB-2736. ServiceLoader finds the parser in the module org.testng.yaml")
  public void aNamedModuleRunsItsTestsFromAYamlSuite() throws Exception {
    Path suite = work.resolve("suite.yaml");
    write(
        suite,
        "name: yaml-suite",
        "tests:",
        "  - name: yaml-test",
        "    classes:",
        "      - com.example.consumer.ConsumerTest");

    ChildRun run =
        runConsumer(
            jars("testng.modulePath") + File.pathSeparator + jars("testng.yamlPath"),
            List.of(),
            List.of(suite.toString()));

    assertThat(run.exitCode()).as("a YAML suite on the module path:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  @Test(description = "GITHUB-3746")
  public void aScriptSelectsTheTestsOfANamedModule() throws Exception {
    ChildRun run =
        runConsumer(
            jars("testng.scriptModulePath"),
            List.of(SCRIPT_SELECTION, "--add-modules", "java.scripting"),
            List.of(suiteWithAScript().toString()));

    assertThat(run.exitCode()).as("a script on the module path:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /** No module of the consumer requires java.scripting, so the JVM leaves it out. */
  @Test(description = "GITHUB-3746")
  public void aScriptWithoutTheScriptingModuleFailsTheRun() throws Exception {
    ChildRun run =
        runConsumer(
            jars("testng.scriptModulePath"),
            List.of(SCRIPT_SELECTION),
            List.of(suiteWithAScript().toString()));

    assertThat(run.exitCode()).as("a run without java.scripting:%n%s", run.output()).isNotZero();
    assertThat(run.output()).contains("add the java.scripting module").doesNotContain("RAN IN");
  }

  /** The script leaves out the {@code slow} method. */
  private Path suiteWithAScript() throws IOException {
    Path suite = work.resolve("suite.xml");
    write(
        suite,
        "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.1.dtd\">",
        "<suite name=\"suite\"><test name=\"test\">",
        "  <method-selectors><method-selector>",
        "    <script language=\"beanshell\">!groups.containsKey(\"slow\")</script>",
        "  </method-selector></method-selectors>",
        "  <classes><class name=\"com.example.consumer.GroupsTest\"/></classes>",
        "</test></suite>");
    return suite;
  }

  private static String jars(String property) {
    return Objects.requireNonNull(
        System.getProperty(property), "the build passes the jars of the consumer as " + property);
  }

  private record ChildRun(int exitCode, String output) {}

  /** Runs the consumer through the command line of TestNG, with every jar as a module. */
  private ChildRun runConsumer(String modulePath, List<String> jvmArgs, List<String> testngArgs)
      throws Exception {
    List<String> launch = new ArrayList<>(jvmArgs);
    launch.addAll(
        List.of(
            "--add-modules",
            "ALL-MODULE-PATH",
            "--module",
            "org.testng.cli/org.testng.cli.jcommander.JCommanderCliRunner",
            "-d",
            work.resolve("test-output").toString()));
    launch.addAll(testngArgs);
    return runConsumer(modulePath, launch);
  }

  /** Compiles the consumer, then starts a JVM with it on the module path and these arguments. */
  private ChildRun runConsumer(String modulePath, List<String> launch) throws Exception {
    Path sources = work.resolve("src").resolve(MODULE);
    write(
        sources.resolve("module-info.java"),
        "module " + MODULE + " {",
        "  requires org.testng;",
        "  opens com.example.consumer to org.testng;",
        "}");
    write(
        sources.resolve("com/example/consumer/ConsumerTest.java"),
        "package com.example.consumer;",
        "import org.testng.annotations.Test;",
        "public class ConsumerTest {",
        "  @Test public void runs() {",
        "    System.out.println(\"RAN IN \" + getClass().getModule().getName()",
        "        + \" WITH \" + Test.class.getModule().getName());",
        "  }",
        "}");
    write(
        sources.resolve("com/example/consumer/GroupsTest.java"),
        "package com.example.consumer;",
        "import org.testng.annotations.Test;",
        "public class GroupsTest extends ConsumerTest {",
        "  @Test(groups = \"slow\") public void slow() {}",
        "}");

    write(
        sources.resolve("com/example/consumer/Main.java"),
        "package com.example.consumer;",
        "import org.testng.ISuite;",
        "import org.testng.ISuiteListener;",
        "import org.testng.TestNG;",
        "import org.testng.annotations.Listeners;",
        "public class Main {",
        "  public static class Listener implements ISuiteListener {",
        "    @Override public void onStart(ISuite suite) {",
        "      System.out.println(\"LISTENER IN \" + getClass().getModule().getName());",
        "    }",
        "  }",
        "  @Listeners(Listener.class)",
        "  public static class ListenedTest extends ConsumerTest {}",
        "  public static void main(String[] args) {",
        "    TestNG testng = new TestNG();",
        "    testng.setOutputDirectory(System.getProperty(\"consumer.output\"));",
        "    testng.setTestClasses(new Class<?>[] {ListenedTest.class});",
        "    testng.run();",
        "    System.exit(testng.getStatus());",
        "  }",
        "}");

    Path classes = work.resolve("classes");
    JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
    String[] javacArgs = {
      "-d",
      classes.toString(),
      "--module-path",
      modulePath,
      "--module-source-path",
      work.resolve("src").toString(),
      "--module",
      MODULE
    };
    ByteArrayOutputStream compilerOutput = new ByteArrayOutputStream();
    int compiled = javac.run(null, compilerOutput, compilerOutput, javacArgs);
    assertThat(compiled)
        .as("javac of a module requiring org.testng:%n%s", compilerOutput.toString())
        .isZero();

    List<String> command = new ArrayList<>();
    command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(
        List.of(
            "-Dconsumer.output=" + work.resolve("test-output"),
            "--module-path",
            modulePath + File.pathSeparator + classes.resolve(MODULE)));
    command.addAll(launch);
    // The output goes to a file, so a child that hangs cannot block a read: the wait below is
    // what bounds the test.
    Path log = work.resolve("child.log");
    Process process =
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    boolean finished = process.waitFor(2, TimeUnit.MINUTES);
    if (!finished) {
      process.destroyForcibly().waitFor(30, TimeUnit.SECONDS);
    }
    String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
    assertThat(finished).as("the child JVM finished within 2 minutes:%n%s", output).isTrue();
    return new ChildRun(process.exitValue(), output);
  }

  private static void deleteRecursively(Path directory) throws IOException {
    try (Stream<Path> paths = Files.walk(directory)) {
      for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
        Files.delete(path);
      }
    }
  }

  private static void write(Path file, String... lines) throws IOException {
    Files.createDirectories(file.getParent());
    Files.write(file, Arrays.asList(lines), StandardCharsets.UTF_8);
  }
}
