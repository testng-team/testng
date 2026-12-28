package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.module.ModuleFinder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.test.ConsumerModules.Result;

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
 *
 * <p>{@link ModuleDescriptorTest} tests the {@code org.testng} module itself.
 */
public class ModulePathConsumerTest {

  private static final String MODULE = "com.example.consumer";

  private static final String SCRIPT_SELECTION = "-Dtestng.script.selection.enabled=true";

  private ConsumerModules modules;

  @BeforeMethod
  public void createWorkFolder() throws IOException {
    modules = new ConsumerModules();
  }

  @AfterMethod(alwaysRun = true)
  public void deleteWorkFolder() throws IOException {
    modules.delete();
  }

  @Test(description = "GITHUB-3771")
  public void aNamedModuleRunsItsTestsAgainstThePublishedJars() throws Exception {
    Result run =
        runConsumer(
            withYaml(), List.of(), List.of("-testclass", "com.example.consumer.ConsumerTest"));

    assertThat(run.exitCode()).as("TestNG on the module path:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  @Test(description = "GITHUB-2736. ServiceLoader finds the parser in the module org.testng.yaml")
  public void aNamedModuleRunsItsTestsFromAYamlSuite() throws Exception {
    Path suite = modules.work().resolve("suite.yaml");
    Files.write(
        suite,
        List.of(
            "name: yaml-suite",
            "tests:",
            "  - name: yaml-test",
            "    classes:",
            "      - com.example.consumer.ConsumerTest"));

    Result run = runConsumer(withYaml(), List.of(), List.of(suite.toString()));

    assertThat(run.exitCode()).as("a YAML suite on the module path:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  @Test(description = "GITHUB-4066. A converter needs no internal package of TestNG")
  public void aNamedModuleReadsASuiteFile() throws Exception {
    Path suite = modules.work().resolve("suite.yaml");
    Files.write(
        suite,
        List.of("name: read", "tests:", "  - name: kept", "    classes:", "      - not.Found"));

    Result run =
        modules.compileAndRun(
            withYaml(),
            List.of(MODULE),
            List.of(
                "--add-modules",
                "ALL-MODULE-PATH",
                "--module",
                MODULE + "/com.example.consumer.ReadSuite",
                suite.toString()));

    assertThat(run.exitCode()).as("a named module reads a suite:%n%s", run.output()).isZero();
    assertThat(run.output()).contains("name=\"read\"", "<class name=\"not.Found\"");
  }

  @Test(description = "GITHUB-3746")
  public void aScriptSelectsTheTestsOfANamedModule() throws Exception {
    Result run =
        runConsumer(
            ConsumerModules.jars("testng.scriptModulePath"),
            List.of(SCRIPT_SELECTION),
            List.of(suiteWithAScript().toString()));

    assertThat(run.exitCode()).as("a script on the module path:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /** A linked runtime can lack java.scripting. On the class path, nothing requires it. */
  @Test(description = "GITHUB-3746")
  public void aScriptOnTheClassPathWithoutTheScriptingModuleFailsTheRun() throws Exception {
    List<Path> jars = ConsumerModules.jars("testng.scriptModulePath");
    Result compiled = modules.compile(jars, MODULE);
    assertThat(compiled.exitCode()).as(compiled.output()).isZero();
    List<Path> classPath = new ArrayList<>(jars);
    classPath.add(modules.classes(MODULE));

    Result run =
        modules.java(
            Path.of(System.getProperty("java.home")),
            List.of(
                SCRIPT_SELECTION,
                "--limit-modules",
                "java.desktop,java.logging,java.xml",
                "-classpath",
                ConsumerModules.path(classPath),
                MODULE + ".Main",
                suiteWithAScript().toString()));

    assertThat(run.exitCode()).as("a run without java.scripting:%n%s", run.output()).isNotZero();
    assertThat(run.output()).contains("needs the java.scripting module").doesNotContain("RAN IN");
  }

  @DataProvider
  public static Object[][] mixedPaths() {
    return new Object[][] {
      {List.of(), "org.testng:testng-script is missing"},
      {List.of("--add-modules", "org.testng.script"), "Module org.testng not found"},
    };
  }

  /**
   * TestNG on the class path is not a module. So nothing adds {@code org.testng.script}, and the
   * JVM cannot add it either, because that module requires {@code org.testng}.
   */
  @Test(dataProvider = "mixedPaths", description = "GITHUB-4048")
  public void theScriptModuleNeedsTestngOnTheModulePath(List<String> options, String message)
      throws Exception {
    List<Path> jars = ConsumerModules.jars("testng.scriptModulePath");
    Result compiled = modules.compile(jars, MODULE);
    assertThat(compiled.exitCode()).as(compiled.output()).isZero();
    Map<Boolean, List<Path>> paths =
        jars.stream()
            .collect(
                Collectors.partitioningBy(
                    jar -> ModuleFinder.of(jar).find("org.testng.script").isPresent()));
    assertThat(paths.get(true)).as("the jar of testng-script").hasSize(1);
    List<Path> classPath = new ArrayList<>(paths.get(false));
    classPath.add(modules.classes(MODULE));
    List<String> arguments = new ArrayList<>(List.of(SCRIPT_SELECTION));
    arguments.addAll(options);
    arguments.addAll(
        List.of(
            "--module-path",
            ConsumerModules.path(paths.get(true)),
            "-classpath",
            ConsumerModules.path(classPath),
            MODULE + ".Main",
            suiteWithAScript().toString()));

    Result run = modules.java(Path.of(System.getProperty("java.home")), arguments);

    assertThat(run.exitCode()).as("TestNG on the class path:%n%s", run.output()).isNotZero();
    assertThat(run.output()).contains(message).doesNotContain("RAN IN");
  }

  /** The script leaves out the {@code slow} method. */
  private Path suiteWithAScript() throws IOException {
    Path suite = modules.work().resolve("suite.xml");
    Files.write(
        suite,
        List.of(
            "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.1.dtd\">",
            "<suite name=\"suite\"><test name=\"test\">",
            "  <method-selectors><method-selector>",
            "    <script language=\"beanshell\">!groups.containsKey(\"slow\")</script>",
            "  </method-selector></method-selectors>",
            "  <classes><class name=\"com.example.consumer.GroupsTest\"/></classes>",
            "</test></suite>"));
    return suite;
  }

  /**
   * Runs the consumer through a command line runner outside of TestNG, with every jar as a module.
   */
  private Result runConsumer(List<Path> modulePath, List<String> jvmArgs, List<String> testngArgs)
      throws Exception {
    List<String> launch = new ArrayList<>(jvmArgs);
    launch.addAll(
        List.of(
            "--add-modules",
            "ALL-MODULE-PATH",
            "--module",
            "com.example.cli/com.example.cli.Runner",
            "-d",
            modules.work().resolve("test-output").toString()));
    launch.addAll(testngArgs);
    return modules.compileAndRun(modulePath, List.of(MODULE, "com.example.cli"), launch);
  }

  private static List<Path> withYaml() {
    List<Path> jars = new ArrayList<>(ConsumerModules.jars("testng.modulePath"));
    jars.addAll(ConsumerModules.jars("testng.yamlPath"));
    return jars;
  }
}
