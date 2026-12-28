package org.testng.test;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleDescriptor.Requires;
import java.lang.module.ModuleFinder;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.test.ConsumerModules.Result;

/**
 * GITHUB-3456. What the {@code org.testng} module of the published jar promises: its descriptor,
 * the services it finds, its optional dependencies, and what it closes. The modules of testng-cli,
 * testng-yaml and testng-script have the same tests (GITHUB-4048).
 *
 * <p>No test here uses {@code --add-modules ALL-MODULE-PATH}, except the one with Guice. That
 * option hides a missing {@code requires} or {@code uses}. {@link ModulePathConsumerTest} has the
 * runs that need it.
 */
public class ModuleDescriptorTest {

  private static final String CONSUMER = "com.example.consumer";

  private static final String MAIN = CONSUMER + "/" + CONSUMER + ".Main";

  private ConsumerModules modules;

  @BeforeMethod
  public void createWorkFolder() throws Exception {
    modules = new ConsumerModules();
  }

  @AfterMethod(alwaysRun = true)
  public void deleteWorkFolder() throws Exception {
    modules.delete();
  }

  /** Both have the same public packages. The OSGi bundle also exports more internal ones. */
  @Test
  public void theDescriptorExportsThePublicPackagesAndTwoInternalOnes() throws Exception {
    List<String> expected = new ArrayList<>();
    try (JarFile file = new JarFile(testngJar().toFile())) {
      String osgiExports = file.getManifest().getMainAttributes().getValue("Export-Package");
      Stream.of(osgiExports.split(","))
          .filter(name -> !name.contains("internal"))
          .forEach(expected::add);
    }
    expected.add("org.testng.internal");
    expected.add("org.testng.internal.annotations");

    assertThat(descriptor().exports())
        .noneMatch(ModuleDescriptor.Exports::isQualified)
        .extracting(ModuleDescriptor.Exports::source)
        .containsExactlyInAnyOrderElementsOf(expected);
  }

  @Test
  public void theJarHasOneDescriptorAndItIsExplicit() throws Exception {
    assertThat(descriptor().isAutomatic()).isFalse();
    try (JarFile file = new JarFile(testngJar().toFile())) {
      assertThat(file.stream().map(Object::toString).filter(n -> n.endsWith("module-info.class")))
          .containsExactly("module-info.class");
    }
  }

  /** What each optional artifact exports and provides (GITHUB-4048). */
  @DataProvider
  public static Object[][] optionalModules() {
    return new Object[][] {
      {"org.testng.cli", Set.of("org.testng.cli"), Map.of()},
      {
        "org.testng.yaml",
        Set.of("org.testng.yaml"),
        Map.of("org.testng.xml.ISuiteParser", List.of("org.testng.yaml.YamlParser"))
      },
      {
        "org.testng.script",
        Set.of(),
        Map.of(
            "org.testng.internal.ScriptSelectors",
            List.of("org.testng.script.internal.ScriptEngineSelectors"))
      },
    };
  }

  @Test(dataProvider = "optionalModules", description = "GITHUB-4048")
  public void anOptionalArtifactIsAnExplicitModule(
      String name, Set<String> exports, Map<String, List<String>> provides) {
    ModuleDescriptor descriptor = descriptor(name);

    assertThat(descriptor.isAutomatic()).isFalse();
    assertThat(descriptor.isOpen()).isFalse();
    assertThat(descriptor.opens()).isEmpty();
    assertThat(descriptor.exports())
        .noneMatch(ModuleDescriptor.Exports::isQualified)
        .extracting(ModuleDescriptor.Exports::source)
        .containsExactlyInAnyOrderElementsOf(exports);
    assertThat(descriptor.provides())
        .extracting(ModuleDescriptor.Provides::service, ModuleDescriptor.Provides::providers)
        .containsExactlyInAnyOrderElementsOf(
            provides.entrySet().stream().map(e -> tuple(e.getKey(), e.getValue())).toList());
  }

  /** The class path reads the services from files, and the module path from the descriptor. */
  @Test(dataProvider = "optionalModules", description = "GITHUB-4048")
  public void theServiceFilesOfAnOptionalArtifactMatchItsDescriptor(
      String name, Set<String> exports, Map<String, List<String>> provides) throws Exception {
    Map<String, List<String>> files = new TreeMap<>();
    String folder = "META-INF/services/";
    try (JarFile file = new JarFile(jar(name).toFile())) {
      for (JarEntry entry : Collections.list(file.entries())) {
        if (entry.getName().startsWith(folder) && !entry.isDirectory()) {
          String content = new String(file.getInputStream(entry).readAllBytes(), UTF_8);
          files.put(entry.getName().substring(folder.length()), content.lines().toList());
        }
      }
    }

    assertThat(files).isEqualTo(provides);
  }

  /** The modules, and the ones that they require only at compile time. */
  @DataProvider
  public static Object[][] explicitModules() {
    return new Object[][] {
      {"org.testng", Set.of("com.google.guice", "org.jspecify")},
      {"org.testng.cli", Set.of("org.jspecify")},
      {"org.testng.yaml", Set.of("org.jspecify")},
      {"org.testng.script", Set.of("org.jspecify")},
    };
  }

  /**
   * {@code jdeps} reads the bytecode and suggests a descriptor. It never suggests {@code static},
   * because it cannot know that a dependency is optional.
   */
  @Test(dataProvider = "explicitModules")
  public void theDescriptorRequiresWhatTheBytecodeUses(String name, Set<String> optional)
      throws Exception {
    List<Path> modulePath = new ArrayList<>(everyJar());
    modulePath.addAll(ConsumerModules.jars("testng.guicePath"));

    Result check =
        modules.execute(
            Path.of(System.getProperty("java.home"), "bin", "jdeps"),
            List.of(
                // The tool translates its messages, and the assertions read them.
                "-J-Duser.language=en",
                "--multi-release",
                "base",
                "--module-path",
                ConsumerModules.path(modulePath),
                "--check",
                name));

    assertThat(check.exitCode()).as("jdeps --check:%n%s", check.output()).isZero();
    assertThat(check.output()).doesNotContain("Missing dependencies");
    Map<String, Boolean> suggested = suggestedRequires(check.output());
    Set<Requires> declared = descriptor(name).requires();
    assertThat(declared)
        .as("jdeps --check:%n%s", check.output())
        .extracting(Requires::name)
        .containsExactlyInAnyOrderElementsOf(suggested.keySet());
    assertThat(declared)
        .filteredOn(requires -> !requires.modifiers().contains(Requires.Modifier.STATIC))
        .as("transitive, when a public signature has a type of the module")
        .allSatisfy(
            requires ->
                assertThat(requires.modifiers().contains(Requires.Modifier.TRANSITIVE))
                    .as(requires.name())
                    .isEqualTo(suggested.get(requires.name())));
    assertThat(declared)
        .filteredOn(requires -> requires.modifiers().contains(Requires.Modifier.STATIC))
        .extracting(Requires::name)
        .containsExactlyInAnyOrderElementsOf(optional);
  }

  /**
   * The jars of Guice and {@code org.jspecify} are not on the module path, neither for javac nor
   * for java.
   */
  @Test
  public void aNamedModuleRunsWithoutTheOptionalModules() throws Exception {
    Result run =
        modules.compileAndRun(requiredJars(), List.of(CONSUMER), List.of("--module", MAIN));

    assertThat(run.exitCode()).as("a module that calls TestNG:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("LISTENER IN " + CONSUMER)
        .contains("RAN IN " + CONSUMER + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /**
   * No module requires {@code com.example.services}. The JVM adds it only because {@code
   * org.testng} declares {@code uses} for its services.
   */
  @Test
  public void testngFindsTheServicesOfANamedModule() throws Exception {
    Path suite = modules.work().resolve("suite.names");
    Files.createFile(suite);

    Result run =
        modules.compileAndRun(
            requiredJars(),
            List.of(CONSUMER, "com.example.services"),
            List.of("--module", MAIN, suite.toString()));

    assertThat(run.exitCode()).as("a run with services:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("PARSER FROM com.example.services")
        .contains("LISTENER FROM com.example.services")
        .contains("RAN IN " + CONSUMER + " WITH org.testng");
  }

  /**
   * The jars of {@code testng-yaml} and {@code testng-script} are only on the module path. The JVM
   * adds their modules, SnakeYAML and the script engine because each one is a service.
   */
  @Test(description = "GITHUB-4048")
  public void testngFindsYamlAndScriptsWithoutAnOption() throws Exception {
    Path suite = modules.work().resolve("suite.yaml");
    Files.write(
        suite,
        List.of(
            "name: yaml-suite",
            "tests:",
            "  - name: yaml-test",
            "    methodSelectors:",
            "      - language: beanshell",
            "        expression: '!groups.containsKey(\"slow\")'",
            "    classes:",
            "      - com.example.consumer.GroupsTest"));

    Result run =
        modules.compileAndRun(
            everyJar(),
            List.of(CONSUMER),
            List.of("-Dtestng.script.selection.enabled=true", "--module", MAIN, suite.toString()));

    assertThat(run.exitCode()).as("a YAML suite with a script:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + CONSUMER + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /** The runner requires {@code org.testng.cli}, and nothing requires the module of the tests. */
  @Test(description = "GITHUB-4048")
  public void aNamedRunnerUsesTheCommandLineOptions() throws Exception {
    Result run =
        modules.compileAndRun(
            ConsumerModules.jars("testng.modulePath"),
            List.of(CONSUMER, "com.example.cli"),
            List.of(
                "--add-modules",
                CONSUMER,
                "--module",
                "com.example.cli/com.example.cli.Runner",
                "-d",
                modules.work().resolve("test-output").toString(),
                "-testclass",
                CONSUMER + ".ConsumerTest"));

    assertThat(run.exitCode()).as("a named runner:%n%s", run.output()).isZero();
    assertThat(run.output()).contains("RAN IN " + CONSUMER + " WITH org.testng");
  }

  /** TestNG hides the error of a missing {@code uses} here, and prints its own short text. */
  @Test
  public void testngFindsTheCommandLineRunnerOfANamedModule() throws Exception {
    Result run =
        modules.compileAndRun(
            requiredJars(),
            List.of(CONSUMER, "com.example.services"),
            List.of("--module", CONSUMER + "/" + CONSUMER + ".NoSuite"));

    assertThat(run.output()).contains("USAGE FROM com.example.services");
  }

  /**
   * Guice is an automatic module. It cannot say that it requires Guava, so this run needs {@code
   * ALL-MODULE-PATH}.
   */
  @Test
  public void aNamedModuleUsesGuice() throws Exception {
    List<Path> modulePath = new ArrayList<>(requiredJars());
    modulePath.addAll(ConsumerModules.jars("testng.guicePath"));

    Result run =
        modules.compileAndRun(
            modulePath,
            List.of("com.example.guice"),
            List.of(
                "--add-modules",
                "ALL-MODULE-PATH",
                "--module",
                "com.example.guice/com.example.guice.Main"));

    assertThat(run.exitCode()).as("a run with Guice:%n%s", run.output()).isZero();
    assertThat(run.output()).contains("INJECTED annotation AND service");
  }

  /**
   * TestNG creates objects of a package that is exported, or open only to it, also in a module
   * layer that the consumer adds. It cannot reach a closed package. The consumer cannot open the
   * private members of TestNG.
   */
  @Test
  public void testngAndItsConsumerKeepTheirEncapsulation() throws Exception {
    Result compiled = modules.compile(requiredJars(), CONSUMER);
    assertThat(compiled.exitCode()).as(compiled.output()).isZero();

    Result run =
        modules.compileAndRun(
            requiredJars(),
            List.of("com.example.access"),
            List.of(
                "--module",
                "com.example.access/com.example.access.Main",
                modules.classes(CONSUMER).toString()));

    assertThat(run.exitCode()).as("the access of TestNG:%n%s", run.output()).isZero();
    assertThat(run.output().lines())
        .contains(
            "CREATE exported true",
            "CREATE opened true",
            "CREATE closed IllegalAccessException",
            "CREATE layer true",
            "RUN exported status 0",
            "RUN opened status 0",
            "RUN layer status 0",
            "DEEP REFLECTION ON org.testng.TestNG InaccessibleObjectException",
            "DEEP REFLECTION ON org.testng.internal.invokers.InvokedMethod"
                + " InaccessibleObjectException")
        .doesNotContain("RAN closed");
    assertThat(run.output())
        .contains("module com.example.access does not \"exports com.example.access.closed\"");
  }

  @Test
  public void aConsumerDoesNotCompileAgainstAClosedPackage() throws Exception {
    Result compiled = modules.compile(requiredJars(), "com.example.internals");

    assertThat(compiled.exitCode()).as(compiled.output()).isNotZero();
    assertThat(compiled.output())
        .contains("org.testng.internal.invokers")
        .contains("org.testng.xml.internal")
        .contains("UsesInternals.java:3:")
        .contains("UsesInternals.java:4:");
  }

  /**
   * {@code jlink} accepts only explicit modules, so this uses the required jars and nothing else.
   */
  @Test
  public void aLinkedImageRunsTheTestsOfANamedModule() throws Exception {
    Result compiled = modules.compile(requiredJars(), CONSUMER);
    assertThat(compiled.exitCode()).as(compiled.output()).isZero();
    List<Path> modulePath = new ArrayList<>(requiredJars());
    modulePath.add(modules.classes(CONSUMER));
    Path image = modules.work().resolve("image");

    Result linked =
        modules.execute(
            Path.of(System.getProperty("java.home"), "bin", "jlink"),
            List.of(
                "--module-path",
                ConsumerModules.path(modulePath),
                "--add-modules",
                CONSUMER,
                "--output",
                image.toString()));
    assertThat(linked.exitCode()).as("jlink:%n%s", linked.output()).isZero();
    Result run = modules.java(image, List.of("--module", MAIN));

    assertThat(run.exitCode()).as("the linked image:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("RAN IN " + CONSUMER + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /**
   * Every module here is explicit. BeanShell is not, so {@code com.example.engine} runs the script.
   */
  @Test(description = "GITHUB-4048")
  public void aLinkedImageHasTheOptionalModules() throws Exception {
    List<Path> jars =
        everyJar().stream()
            .filter(
                jar -> !ModuleFinder.of(jar).findAll().iterator().next().descriptor().isAutomatic())
            .toList();
    Result compiled = modules.compile(jars, CONSUMER, "com.example.cli", "com.example.engine");
    assertThat(compiled.exitCode()).as(compiled.output()).isZero();
    List<Path> modulePath = new ArrayList<>(jars);
    modulePath.add(modules.classes(CONSUMER));
    modulePath.add(modules.classes("com.example.cli"));
    modulePath.add(modules.classes("com.example.engine"));
    Path image = modules.work().resolve("image");
    Path suite = modules.work().resolve("suite.yaml");
    Files.write(
        suite,
        List.of(
            "name: yaml-suite",
            "tests:",
            "  - name: yaml-test",
            "    methodSelectors:",
            "      - language: group",
            "        expression: slow",
            "    classes:",
            "      - com.example.consumer.GroupsTest"));

    Result linked =
        modules.execute(
            Path.of(System.getProperty("java.home"), "bin", "jlink"),
            List.of(
                "--module-path",
                ConsumerModules.path(modulePath),
                "--add-modules",
                CONSUMER + ",com.example.cli,com.example.engine,org.testng.yaml,org.testng.script",
                "--output",
                image.toString()));
    assertThat(linked.exitCode()).as("jlink:%n%s", linked.output()).isZero();
    Result run =
        modules.java(
            image,
            List.of(
                "-Dtestng.script.selection.enabled=true",
                "--add-modules",
                CONSUMER,
                "--module",
                "com.example.cli/com.example.cli.Runner",
                "-d",
                modules.work().resolve("test-output").toString(),
                suite.toString()));

    assertThat(run.exitCode()).as("the linked image:%n%s", run.output()).isZero();
    assertThat(run.output())
        .contains("SCRIPT IN com.example.engine")
        .contains("RAN IN " + CONSUMER + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  /** Each optional artifact, with what a build resolves for it, and a script engine. */
  private static List<Path> everyJar() {
    return Stream.of("testng.modulePath", "testng.yamlPath", "testng.scriptModulePath")
        .flatMap(property -> ConsumerModules.jars(property).stream())
        .distinct()
        .toList();
  }

  /** The published testng.jar and SLF4J, which are the only jars that the module needs. */
  private static List<Path> requiredJars() {
    List<Path> jars =
        ConsumerModules.jars("testng.modulePath").stream()
            .filter(
                jar ->
                    ModuleFinder.of(jar).findAll().stream()
                        .map(module -> module.descriptor().name())
                        .anyMatch(Set.of("org.testng", "org.slf4j")::contains))
            .toList();
    assertThat(jars).as("testng.jar and slf4j-api.jar").hasSize(2);
    return jars;
  }

  /**
   * Reads the suggestion of {@code jdeps --check}, which has no format for programs. The result has
   * the name of each module, and whether the suggestion has {@code transitive}. The output is:
   *
   * <pre>
   * org.testng (file:///path/testng.jar)
   *   [Module descriptor]
   *     requires org.slf4j (@2.0.18);
   *   [Suggested module descriptor for org.testng]
   *     requires mandated java.base;
   *     requires transitive java.xml;
   *     requires org.slf4j;
   *   [Transitive reduced graph for org.testng]
   *     requires org.slf4j;
   * </pre>
   */
  private static Map<String, Boolean> suggestedRequires(String output) {
    Map<String, Boolean> requires =
        output
            .lines()
            .dropWhile(line -> !line.contains("[Suggested module descriptor"))
            .skip(1)
            .map(String::trim)
            .takeWhile(line -> line.startsWith("requires "))
            .map(line -> line.replace(";", "").split(" "))
            .collect(
                Collectors.toMap(
                    words -> words[words.length - 1],
                    words -> List.of(words).contains("transitive"),
                    (first, second) -> first,
                    TreeMap::new));
    assertThat(requires).as("the suggestion of this output:%n%s", output).isNotEmpty();
    return requires;
  }

  private static ModuleDescriptor descriptor() {
    return descriptor("org.testng");
  }

  private static ModuleDescriptor descriptor(String module) {
    return ModuleFinder.of(jar(module)).find(module).orElseThrow().descriptor();
  }

  private static Path jar(String module) {
    return module.equals("org.testng")
        ? testngJar()
        : everyJar().stream()
            .filter(jar -> ModuleFinder.of(jar).find(module).isPresent())
            .findFirst()
            .orElseThrow();
  }

  private static Path testngJar() {
    try {
      return Path.of(TestNG.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }
}
