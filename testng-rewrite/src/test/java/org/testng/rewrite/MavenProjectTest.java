package org.testng.rewrite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.java.Assertions.mavenProject;
import static org.openrewrite.java.Assertions.srcMainJava;
import static org.openrewrite.java.Assertions.srcTestJava;
import static org.openrewrite.java.Assertions.srcTestResources;
import static org.openrewrite.maven.Assertions.pomXml;
import static org.openrewrite.xml.Assertions.xml;
import static org.openrewrite.yaml.Assertions.yaml;
import static org.testng.rewrite.Recipes.recipe;
import static org.testng.rewrite.Recipes.sample;
import static org.testng.rewrite.Recipes.testng7;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.maven.MavenExecutionContextView;
import org.openrewrite.maven.MavenSettings;
import org.openrewrite.maven.tree.MavenRepository;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;
import org.openrewrite.test.SourceSpecs;
import org.openrewrite.test.TypeValidation;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Checks the version and the dependencies that a Maven project gets. */
public class MavenProjectTest implements RewriteTest {

  private static final String TESTNG_8 = System.getProperty("testng.rewrite.version");
  private static final Pattern DEPENDENCY =
      Pattern.compile(
          "<artifactId>([^<]*)</artifactId>\\s*<version>([^<]*)</version>\\s*<scope>([^<]*)</scope>");

  private static final String CONVERTER =
      "package x;\n\nimport org.testng.Converter;\n\nclass Suites {\n    void convert() throws Exception {\n"
          + "        Converter.main(new String[] {\"suite.xml\"});\n    }\n}\n";
  private static final String REFERENCE =
      "package x;\n\nimport static %s;\n\nclass Checks {\n    void check() {\n        %sChecks::fail);\n"
          + "    }\n\n    static void fail() {\n        throw new Error();\n    }\n}\n";
  private static final String PARENTHESES = REFERENCE.replace("Checks::fail)", "(Checks::fail))");
  private static final String ADD_CLI =
      "/* TODO TestNG 8: add the dependency org.testng:testng-cli-jcommander, which has this class. */\n\n";
  /** TestNG 7.13 already has the class with this name. */
  private static final String QUALIFIED =
      CONVERTER
          .replace("import org.testng.Converter;\n\n", "")
          .replace("Converter.main", "org.testng.cli.jcommander.Converter.main");
  /** The build makes an empty artifact with this version. */
  private static final String CLI_JCOMMANDER = "0-stub";

  private static final String CONFIGURER =
      "package x;\n\nimport org.testng.cli.CliConfigurer;\nimport org.testng.cli.CliOptions;\n\n"
          + "class Options {\n    void validate() {\n        CliConfigurer.validate(new CliOptions());\n"
          + "    }\n}\n";
  private static final String SCRIPT =
      "package x;\n\nimport org.testng.TestNG;\n\nclass Suites {\n    void run(TestNG testng) {\n"
          + "        testng.setScriptSelectionEnabled(true);\n    }\n}\n";
  private static final String ECLIPSE =
      "package x;\n\nimport org.testng.internal.EclipseInterface;\n\nclass Messages {\n"
          + "    String left = EclipseInterface.ASSERT_LEFT;\n}\n";

  private static final String PARAMETER =
      "package com.beust.jcommander;\n\npublic @interface Parameter {\n    String[] names();\n}\n";

  private static final String MANAGED =
      "  <dependencyManagement>\n    <dependencies>"
          + dependencyOn("parameters", "runtime")
          + "\n    </dependencies>\n  </dependencyManagement>\n";

  @Override
  public void defaults(RecipeSpec spec) {
    MavenExecutionContextView context =
        MavenExecutionContextView.view(new InMemoryExecutionContext());
    // The settings give the mirror of Maven Central, if the machine has one.
    context.setMavenSettings(MavenSettings.readMavenSettingsFromDisk(context));
    // The settings also hide the other repositories of the context, but not the local one.
    context.setLocalRepository(
        MavenRepository.MAVEN_LOCAL_DEFAULT.withUri(
            new File(System.getProperty("testng.rewrite.testng8")).toURI().toString()));
    context.setAddLocalRepository(true);
    spec.executionContext(context)
        .recipe(recipe("MigrateToTestNG8"))
        .parser(testng7())
        .typeValidationOptions(TypeValidation.none());
  }

  @DataProvider
  public Object[][] projects() {
    String yaml = "testng-yaml " + TESTNG_8 + " test";
    String script = "testng-script " + TESTNG_8 + " test";
    return new Object[][] {
      {"no assertion", 1, unchanged("PlainTest"), List.of()},
      {"TestNG assertions", 1, changed("AssertTest"), List.of("assertj-core 3 test")},
      {
        "assertions that stay",
        2,
        unchanged("AssertJUnitTest"),
        List.of("testng-asserts 1.0.1 test")
      },
      {"static imports", 1, changed("StaticAssertTest"), List.of("assertj-core 3 test")},
      {
        "assertion with a method reference",
        1,
        srcTestJava(
            java(
                String.format(
                    REFERENCE, "org.testng.Assert.expectThrows", "expectThrows(Error.class, "),
                String.format(
                    REFERENCE,
                    "org.assertj.core.api.Assertions.assertThatExceptionOfType",
                    "assertThatExceptionOfType(Error.class).isThrownBy("))),
        List.of("assertj-core 3 test")
      },
      {
        "assertion with a method reference in parentheses",
        1,
        srcTestJava(
            java(
                String.format(
                    PARENTHESES, "org.testng.Assert.expectThrows", "expectThrows(Error.class, "),
                String.format(
                    PARENTHESES,
                    "org.assertj.core.api.Assertions.assertThatExceptionOfType",
                    "assertThatExceptionOfType(Error.class).isThrownBy("))),
        List.of("assertj-core 3 test")
      },
      {"JCommander", 2, unchanged("Options"), List.of("jcommander 3.0 test")},
      {
        "command line without JCommander",
        2,
        srcTestJava(java(CONFIGURER)),
        List.of("testng-cli " + TESTNG_8 + " test")
      },
      {"script in the code", 1, srcTestJava(java(SCRIPT)), List.of(script)},
      {
        "internal type of testng-asserts",
        2,
        srcTestJava(java(ECLIPSE)),
        List.of("testng-asserts 1.0.1 test")
      },
      {"YAML suite", 1, srcTestResources(yaml(sample("suite.yaml"))), List.of(yaml)},
      {
        "YAML suite without a name",
        1,
        srcTestResources(yaml(sample("suite.yaml").replace("name: Suite\n", ""))),
        List.of(yaml)
      },
      {
        "YAML suite with a script",
        1,
        srcTestResources(yaml(sample("script.yaml"))),
        List.of(yaml, script)
      },
      {
        "YAML file that is not a suite",
        1,
        srcTestResources(yaml(sample("workflow.yaml"))),
        List.of()
      },
      {"XML suite", 1, srcTestResources(xml(sample("suite.xml"))), List.of()},
      {"XML suite with a script", 1, srcTestResources(xml(sample("script.xml"))), List.of(script)},
    };
  }

  @Test(dataProvider = "projects")
  public void theProjectGetsOnlyTheDependenciesThatItNeeds(
      String project, int cycles, SourceSpecs sources, List<String> added) {
    migrate(spec -> spec.expectedCyclesThatMakeChanges(cycles), sources, added);
  }

  @DataProvider
  public Object[][] referencesToTheInterface() {
    return new Object[][] {
      {"org.testng.Assert.ThrowingRunnable check = Checks::fail"},
      {"Api.run(Checks::fail)"},
      {"Api.runAll(Checks::fail, Checks::fail)"},
      {"new Api(Checks::fail)"},
      {"Api.last = Checks::fail"},
      {"Api.all().add(Checks::fail)"},
      {"Api.run(true ? Checks::fail : Checks::fail)"},
    };
  }

  /**
   * The class {@code Api} of another module names the interface of TestNG, and most of the uses do
   * not. An assertion that moves to AssertJ, with the same method reference, does not hide the use.
   */
  @Test(dataProvider = "referencesToTheInterface")
  public void aMethodReferenceThatStillNeedsTestNGGetsTheAssertions(String use) {
    String api =
        "package x;\n\nimport org.testng.Assert.ThrowingRunnable;\n\npublic class Api {\n"
            + "    public static ThrowingRunnable last;\n\n    public Api(ThrowingRunnable check) {}\n\n"
            + "    public static void run(ThrowingRunnable check) {}\n\n"
            + "    public static void runAll(ThrowingRunnable... checks) {}\n\n"
            + "    public static java.util.List<ThrowingRunnable> all() {\n        return null;\n    }\n}\n";
    String checks =
        "package x;\n\nimport static %s;\n\nclass Checks {\n    void check() {\n        %sChecks::fail);\n        "
            + use
            + ";\n    }\n\n    static void fail() {\n        throw new Error();\n    }\n}\n";
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(2),
        mavenProject(
            "api",
            srcMainJava(java(api)),
            pomXml(module("api"), pom -> pom.after(actual -> actual))),
        mavenProject(
            "sample",
            srcTestJava(
                java(
                    String.format(
                        checks, "org.testng.Assert.expectThrows", "expectThrows(Error.class, "),
                    String.format(
                        checks,
                        "org.assertj.core.api.Assertions.assertThatExceptionOfType",
                        "assertThatExceptionOfType(Error.class).isThrownBy("))),
            pomXml(
                sample("before/pom.xml"),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrder(
                                  "testng ${testng.version} test",
                                  "assertj-core 3 test",
                                  "testng-asserts 1.0.1 test");
                          return actual;
                        }))));
  }

  @DataProvider
  public Object[][] commandLines() {
    String cli = "testng-cli-jcommander " + CLI_JCOMMANDER;
    String yaml = "testng-yaml " + TESTNG_8 + " test";
    return new Object[][] {
      {"in the tests", "", 1, srcTestJava(launcher(ADD_CLI)), List.of()},
      {"in the main code", "", 1, srcMainJava(launcher(ADD_CLI)), List.of()},
      {"converter", "", 2, srcTestJava(converter(ADD_CLI)), List.of(yaml)},
      {"in the tests", CLI_JCOMMANDER, 2, srcTestJava(launcher("")), List.of(cli + " test")},
      {"in the main code", CLI_JCOMMANDER, 2, srcMainJava(launcher("")), List.of(cli + " compile")},
      {"converter", CLI_JCOMMANDER, 2, srcTestJava(converter("")), List.of(cli + " test", yaml)},
      {
        "without an import",
        CLI_JCOMMANDER,
        2,
        srcTestJava(java(QUALIFIED)),
        List.of(cli + " test", yaml)
      },
    };
  }

  /** Runs with and without a version, whatever the build puts in the recipe. */
  @Test(dataProvider = "commandLines")
  public void theProjectGetsTheCommandLineOnceAVersionIsPublished(
      String project, String version, int cycles, SourceSpecs sources, List<String> added) {
    List<Recipe> steps = new ArrayList<>(recipe("MigrateToTestNG8").getRecipeList());
    assertThat(steps).filteredOn(AddCliJCommander.class::isInstance).hasSize(1);
    steps.replaceAll(
        step -> step instanceof AddCliJCommander ? new AddCliJCommander(version) : step);
    migrate(
        spec -> spec.recipes(steps.toArray(new Recipe[0])).expectedCyclesThatMakeChanges(cycles),
        sources,
        added);
  }

  private void migrate(Consumer<RecipeSpec> settings, SourceSpecs sources, List<String> added) {
    rewriteRun(
        settings,
        mavenProject(
            "sample",
            sources,
            pomXml(
                sample("before/pom.xml"),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(actual)
                              .contains("<testng.version>" + TESTNG_8 + "</testng.version>");
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrderElementsOf(
                                  Stream.concat(
                                          Stream.of("testng ${testng.version} test"),
                                          added.stream())
                                      .collect(Collectors.toList()));
                          return actual;
                        }))));
  }

  @DataProvider
  public Object[][] projectsThatDeclareTheDependency() {
    return new Object[][] {
      {
        "org.assertj",
        "assertj-core",
        "3.7.0",
        changed("StaticAssertTest"),
        "assertj-core 3 test",
        1
      },
      {
        "org.assertj", "assertj-core", "3.7.0", unchanged("PlainTest"), "assertj-core 3.7.0 test", 1
      },
      {"com.beust", "jcommander", "1.82", unchanged("Options"), "jcommander 1.82 test", 1},
    };
  }

  @Test(dataProvider = "projectsThatDeclareTheDependency")
  public void theProjectKeepsItsOwnDependency(
      String group,
      String artifact,
      String version,
      SourceSpecs sources,
      String expected,
      int cycles) {
    dependencyOfTheProject(group, artifact, version, "test", sources, cycles, expected);
  }

  @DataProvider
  public Object[][] libraries() {
    return new Object[][] {
      {"org.reactivestreams", "reactive-streams-tck", "1.0.4", true},
      // Its dependency on TestNG is optional.
      {"com.facebook.airlift", "testing", "0.200", true},
      // This one depends on TestNG too, but calls no assertion.
      {"org.uncommons", "reportng", "1.1.4", false},
      {"org.apache.commons", "commons-lang3", "3.18.0", false},
    };
  }

  @Test(dataProvider = "libraries")
  public void onlyALibraryThatCallsTheAssertionsBringsThem(
      String group, String artifact, String version, boolean calls) {
    String library = artifact + " " + version + " test";
    dependencyOfTheProject(
        group,
        artifact,
        version,
        "test",
        unchanged("PlainTest"),
        calls ? 2 : 1,
        calls ? new String[] {library, "testng-asserts 1.0.1 test"} : new String[] {library});
  }

  @DataProvider
  public Object[][] scopes() {
    // The main code compiles without a dependency of the scopes runtime and test.
    return new Object[][] {
      {"runtime", "compile"},
      {"test", "compile"},
      {"provided", "provided"},
      {"compile", "compile"},
    };
  }

  @Test(dataProvider = "scopes")
  public void theMainCodeCompilesWithTheDependencyThatItUses(String before, String after) {
    dependencyOfTheProject(
        "com.beust",
        "jcommander",
        "1.82",
        before,
        srcMainJava(java(sample("before/Options.java"))),
        before.equals(after) ? 1 : 2,
        "jcommander 1.82 " + after);
  }

  @DataProvider
  public Object[][] declaredTypes() {
    // The name of a top level type can contain a dollar.
    return new Object[][] {{"Parameter"}, {"Parameter$Flag"}};
  }

  /** The build of JCommander uses the types of JCommander, and declares them. */
  @Test(dataProvider = "declaredTypes")
  public void aProjectDoesNotGetTheArtifactThatItBuilds(String type) {
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(1),
        mavenProject(
            "sample",
            srcMainJava(java(PARAMETER.replace("@interface Parameter", "@interface " + type))),
            srcTestJava(java(sample("before/Options.java").replace("Parameter", type))),
            pomXml(
                sample("before/pom.xml"),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(dependencies(actual))
                              .containsExactly("testng ${testng.version} test");
                          return actual;
                        }))));
  }

  @DataProvider
  public Object[][] modules() {
    return new Object[][] {
      // The type comes from another module, or from the library that TestNG 7 brings.
      {"parameters", List.of()}, {"unrelated", List.of("jcommander 3.0 test")},
    };
  }

  /** The module {@code parameters} declares the type that the other module uses. */
  @Test(dataProvider = "modules")
  public void aModuleOnlyGetsTheTypesOfTheModulesThatItDependsOn(
      String dependency, List<String> added) {
    String declared =
        "  <dependencies>\n    <dependency>\n      <groupId>com.example</groupId>\n      <artifactId>"
            + dependency
            + "</artifactId>\n      <version>1</version>\n    </dependency>";
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(added.isEmpty() ? 1 : 2),
        mavenProject("parameters", srcMainJava(java(PARAMETER)), pomXml(module("parameters"))),
        mavenProject("unrelated", pomXml(module("unrelated"))),
        mavenProject(
            "sample",
            unchanged("Options"),
            pomXml(
                sample("before/pom.xml").replace("  <dependencies>", declared),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrderElementsOf(
                                  Stream.concat(
                                          Stream.of(
                                              dependency + " 1 compile",
                                              "testng ${testng.version} test"),
                                          added.stream())
                                      .collect(Collectors.toList()));
                          return actual;
                        }))));
  }

  @DataProvider
  public Object[][] scopesOfModules() {
    String jcommander = "jcommander 3.0 compile";
    return new Object[][] {
      {"parameters", "compile", List.of()},
      {"parameters", "provided", List.of()},
      {"parameters", "runtime", List.of(jcommander)},
      {"bridge", "compile", List.of()},
      {"bridge", "runtime", List.of(jcommander)},
      {"hiding", "compile", List.of(jcommander)},
      {"parameters", "${scope}", List.of(jcommander)},
      {"parameters", "managed", List.of(jcommander)},
    };
  }

  /**
   * The modules {@code bridge} and {@code hiding} depend on the module {@code parameters}. The
   * second one needs it only at runtime. Maven also reads a scope from a property and from the
   * dependency management.
   */
  @Test(dataProvider = "scopesOfModules")
  public void theMainCodeDoesNotSeeTheTypesOfTheScopeRuntime(
      String dependency, String scope, List<String> added) {
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(added.isEmpty() ? 1 : 2),
        mavenProject("parameters", srcMainJava(java(PARAMETER)), pomXml(module("parameters"))),
        mavenProject("bridge", pomXml(module("bridge", "compile"))),
        mavenProject("hiding", pomXml(module("hiding", "managed"))),
        mavenProject(
            "sample",
            srcMainJava(java(sample("before/Options.java"))),
            pomXml(
                sample("before/pom.xml")
                    .replace(
                        "  <dependencies>", "  <dependencies>" + dependencyOn(dependency, scope))
                    .replace(
                        "  <properties>",
                        (scope.equals("managed") ? MANAGED : "")
                            + "  <properties>\n    <scope>runtime</scope>"),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(dependencies(actual))
                              .filteredOn(artifact -> artifact.startsWith("jcommander"))
                              .isEqualTo(added);
                          return actual;
                        }))));
  }

  /** A module that depends on the module {@code parameters}. */
  private static String module(String artifact, String scope) {
    return module(artifact)
        .replace(
            "</project>",
            MANAGED
                + "  <dependencies>"
                + dependencyOn("parameters", scope)
                + "\n  </dependencies>\n</project>");
  }

  /** The scope {@code managed} leaves the scope to {@link #MANAGED}. */
  private static String dependencyOn(String module, String scope) {
    return "\n    <dependency>\n      <groupId>com.example</groupId>\n      <artifactId>"
        + module
        + "</artifactId>\n      <version>1</version>"
        + (scope.equals("managed") ? "" : "\n      <scope>" + scope + "</scope>")
        + "\n    </dependency>";
  }

  @Test
  public void theMainCodeDoesNotSeeTheTypesOfTheTests() {
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(2),
        mavenProject(
            "sample",
            srcTestJava(java(PARAMETER)),
            srcMainJava(java(sample("before/Options.java"))),
            pomXml(
                sample("before/pom.xml"),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrder(
                                  "testng ${testng.version} test", "jcommander 3.0 compile");
                          return actual;
                        }))));
  }

  @DataProvider
  public Object[][] nestedTypes() {
    return new Object[][] {{true}, {false}};
  }

  /** The pattern names only the top level type, and the code uses only the nested one. */
  @Test(dataProvider = "nestedTypes")
  public void aNestedTypeCountsAsItsTopLevelType(boolean declared) {
    String outer =
        "package com.beust.jcommander;\n\npublic class JCommander {\n    public static class Builder {}\n}\n";
    String user =
        "package x;\n\nimport com.beust.jcommander.JCommander.Builder;\n\n"
            + "class Options {\n    Builder builder;\n}\n";
    SourceSpecs pom =
        declared
            ? pomXml(sample("before/pom.xml"))
            : pomXml(
                sample("before/pom.xml"),
                spec ->
                    spec.after(
                        actual -> {
                          assertThat(dependencies(actual)).contains("jcommander 1.82 test");
                          return actual;
                        }));
    rewriteRun(
        spec ->
            spec.recipe(
                    new AddMissingDependency(
                        "com.beust",
                        "jcommander",
                        "1.82",
                        "com.beust.jcommander.JCommander",
                        null,
                        null,
                        null))
                .validateRecipeSerialization(false)
                .expectedCyclesThatMakeChanges(declared ? 0 : 1),
        mavenProject(
            "sample",
            declared ? srcMainJava(java(outer)) : srcMainJava(),
            srcTestJava(java(user)),
            pom));
  }

  @Test
  public void theGuiceRecipeChangesTheDependenciesAndTheImports() {
    String source =
        "package x;\n\nimport %s.inject.Inject;\n\nclass Service {\n    @Inject\n    Service() {}\n}\n";
    rewriteRun(
        spec -> spec.recipe(recipe("MigrateGuiceInjectToJakarta")),
        mavenProject(
            "sample",
            srcMainJava(java(String.format(source, "javax"), String.format(source, "jakarta"))),
            pomXml(sample("before/guice.pom.xml"), sample("after/guice.pom.xml"))));
  }

  @Test
  public void theTestngMigrationKeepsTheJavaVersion() {
    String beforePom =
        sample("before/pom.xml")
            .replace("\r\n", "\n")
            .replace(
                "  <properties>\n",
                "  <properties>\n    <maven.compiler.release>11</maven.compiler.release>\n"
                    + "    <maven.compiler.testRelease>21</maven.compiler.testRelease>\n");
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(1),
        mavenProject(
            "sample",
            changed("AssertTest"),
            pomXml(
                beforePom,
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(actual)
                              .contains("<maven.compiler.release>11</maven.compiler.release>")
                              .contains(
                                  "<maven.compiler.testRelease>21</maven.compiler.testRelease>")
                              .contains("<testng.version>" + TESTNG_8 + "</testng.version>");
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrder(
                                  "testng ${testng.version} test", "assertj-core 3 test");
                          return actual;
                        }))));
  }

  @Test
  public void theJava21AndTestng8MigrationsUpgradeBothAndAreIdempotent() {
    String beforePom =
        sample("before/pom.xml")
            .replace("\r\n", "\n")
            .replace(
                "  <properties>\n",
                "  <properties>\n    <maven.compiler.release>11</maven.compiler.release>\n");
    List<String> afterJava21Pom = new ArrayList<>();
    rewriteRun(
        spec ->
            spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21"))
                .expectedCyclesThatMakeChanges(1),
        mavenProject(
            "sample",
            srcTestJava(java(sample("before/AssertTest.java"))),
            pomXml(
                beforePom,
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(actual)
                              .contains("<maven.compiler.release>21</maven.compiler.release>")
                              .contains("<testng.version>7.13.0</testng.version>");
                          assertThat(dependencies(actual))
                              .containsExactly("testng ${testng.version} test");
                          afterJava21Pom.add(actual);
                          return actual;
                        }))));

    List<String> afterTestng8Pom = new ArrayList<>();
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(1),
        mavenProject(
            "sample",
            changed("AssertTest"),
            pomXml(
                afterJava21Pom.get(0),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(actual)
                              .contains("<maven.compiler.release>21</maven.compiler.release>")
                              .contains("<testng.version>" + TESTNG_8 + "</testng.version>");
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrder(
                                  "testng ${testng.version} test", "assertj-core 3 test");
                          afterTestng8Pom.add(actual);
                          return actual;
                        }))));

    rewriteRun(
        spec -> spec.recipe(Recipes.external("org.openrewrite.java.migrate.UpgradeToJava21")),
        mavenProject(
            "sample",
            srcTestJava(java(sample("after/AssertTest.java"))),
            pomXml(afterTestng8Pom.get(0))));
    rewriteRun(
        spec -> spec.recipe(recipe("MigrateToTestNG8")),
        mavenProject(
            "sample",
            srcTestJava(java(sample("after/AssertTest.java"))),
            pomXml(afterTestng8Pom.get(0))));
  }

  /** Runs the migration on a project that declares one more dependency. */
  private void dependencyOfTheProject(
      String group,
      String artifact,
      String version,
      String scope,
      SourceSpecs sources,
      int cycles,
      String... expected) {
    String declared =
        String.format(
            "  <dependencies>\n    <dependency>\n      <groupId>%s</groupId>\n"
                + "      <artifactId>%s</artifactId>\n      <version>%s</version>\n"
                + "      <scope>%s</scope>\n    </dependency>",
            group, artifact, version, scope);
    rewriteRun(
        spec -> spec.expectedCyclesThatMakeChanges(cycles),
        mavenProject(
            "sample",
            sources,
            pomXml(
                sample("before/pom.xml").replace("  <dependencies>", declared),
                pom ->
                    pom.after(
                        actual -> {
                          assertThat(dependencies(actual))
                              .containsExactlyInAnyOrderElementsOf(
                                  Stream.concat(
                                          Stream.of("testng ${testng.version} test"),
                                          Stream.of(expected))
                                      .toList());
                          return actual;
                        }))));
  }

  private static String module(String artifact) {
    return "<project>\n  <modelVersion>4.0.0</modelVersion>\n  <groupId>com.example</groupId>\n"
        + "  <artifactId>"
        + artifact
        + "</artifactId>\n  <version>1</version>\n</project>\n";
  }

  private static SourceSpecs unchanged(String file) {
    return srcTestJava(java(sample("before/" + file + ".java")));
  }

  private static SourceSpecs changed(String file) {
    return srcTestJava(java(sample("before/" + file + ".java"), sample("after/" + file + ".java")));
  }

  private static SourceSpecs launcher(String todo) {
    String after = sample("after/Launcher.java");
    // Git writes the samples with CRLF on Windows, and the recipe keeps the line ends of a file.
    String comment = after.contains("\r\n") ? todo.replace("\n", "\r\n") : todo;
    return java(
        sample("before/Launcher.java"),
        after.replace("import org.testng.cli.", comment + "import org.testng.cli."));
  }

  private static SourceSpecs converter(String todo) {
    return java(
        CONVERTER,
        CONVERTER.replace(
            "import org.testng.Converter", todo + "import org.testng.cli.jcommander.Converter"));
  }

  private static List<String> dependencies(String pom) {
    // A dependency without a scope has the scope compile.
    String scoped =
        pom.replaceAll(
            "</version>(\\s*)</dependency>", "</version><scope>compile</scope>$1</dependency>");
    return DEPENDENCY
        .matcher(scoped)
        .results()
        .map(
            dependency ->
                dependency.group(1)
                    + " "
                    + version(dependency.group(2))
                    + " "
                    + dependency.group(3))
        .collect(Collectors.toList());
  }

  /** The recipe takes the last version 3 of AssertJ, which changes without us. */
  private static String version(String version) {
    Matcher assertj = Pattern.compile("(3)\\.[2-9]\\d\\.\\d+").matcher(version);
    return assertj.matches() ? assertj.group(1) : version;
  }
}
