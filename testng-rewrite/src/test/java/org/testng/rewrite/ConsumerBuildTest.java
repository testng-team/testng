package org.testng.rewrite;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.testng.annotations.Test;

/**
 * Migrates whole projects with the commands of the README: a real Gradle or Maven, the published
 * artifacts of this build, and the version of Java that the project uses before the migration.
 *
 * <p>Each project runs its tests with TestNG 7, runs the recipe, moves to Java 21 and runs its
 * tests with TestNG 8.
 */
public class ConsumerBuildTest {

  private static final String VERSION = System.getProperty("testng.rewrite.version");
  /** Empty until a version of testng-cli-jcommander is published. */
  private static final String CLI_JCOMMANDER = System.getProperty("testng.rewrite.cliJCommander");

  private static final String MIGRATE_JAVA_VERSION = "3.42.0";
  private static final String MAVEN_REWRITE_PLUGIN =
      "org.openrewrite.maven:rewrite-maven-plugin:6.46.1:run";

  private static final Path WORK = Path.of(System.getProperty("testng.rewrite.work"));

  /** The wrapper of TestNG itself gives the version of Gradle. */
  @Test
  public void aGradleProjectMovesFromJava17() throws Exception {
    Path project = copy("gradle-kotlin");
    addConverter(project, "converter");
    copyWrapper(project, "");
    gradle(project, 17, "test");
    gradle(project, 17, "rewriteRun", "--no-parallel");
    checkConverter(project, "converter", "converter/build.gradle.kts");

    assertThat(read(project, "gradle/libs.versions.toml"))
        .contains("shared = \"7.13.0\"")
        .contains("testng = { module = \"org.testng:testng\", version = \"" + VERSION + "\" }");
    assertThat(read(project, "compile-only/build.gradle.kts"))
        .contains("testCompileOnly(\"org.assertj:assertj-core:")
        .contains("testRuntimeOnly(\"org.assertj:assertj-core:");
    assertThat(read(project, "runtime-only/build.gradle.kts"))
        .contains("testImplementation(\"org.assertj:assertj-core:");
    assertThat(read(project, "own-parameters/build.gradle.kts")).doesNotContain("jcommander");
    assertThat(read(project, "exporting/build.gradle.kts")).doesNotContain("jcommander");
    assertThat(read(project, "hiding/build.gradle.kts")).doesNotContain("jcommander");
    assertThat(read(project, "library-parameters/build.gradle.kts"))
        .contains("testImplementation(\"org.jcommander:jcommander:");
    assertThat(read(project, "not-transitive/build.gradle.kts"))
        .contains("testImplementation(\"org.jcommander:jcommander:");
    assertThat(read(project, "parameters/build.gradle.kts"))
        .contains("\"extraTestImplementation\"(\"org.jcommander:jcommander:");

    replace(
        project, "build.gradle.kts", "JavaLanguageVersion.of(17)", "JavaLanguageVersion.of(21)");
    gradle(project, 17, "test");
    assertTestClasses(project, 11);
  }

  /** Gradle 8 is the last version that runs on Java 11. */
  @Test
  public void aGradleProjectMovesFromJava11() throws Exception {
    Path project = copy("gradle-groovy");
    addConverter(project, "");
    copyWrapper(project, "8.14.3");
    gradle(project, 11, "test");
    gradle(project, 11, "rewriteRun", "--no-parallel");
    checkConverter(project, "", "main.gradle");
    assertThat(read(project, "main.gradle"))
        .contains("testImplementation 'org.testng:testng:" + VERSION + "'")
        .contains("testImplementation('org.testng:testng-yaml:" + VERSION + "')")
        .contains("org.testng:testng-cli:" + VERSION)
        .doesNotContain("requireCapability");
    assertThat(read(project, "gradle/publishing.gradle")).doesNotContain("dependencies");
    assertThat(read(project, "jar.gradle")).doesNotContain("dependencies");
    replace(project, "main.gradle", "VERSION_11", "VERSION_21");
    gradle(project, 21, "test");
    assertTestClasses(project, 2);
  }

  @Test
  public void aMavenProjectMovesFromJava11() throws Exception {
    Path project = copy("maven");
    addConverter(project, "");
    maven(project, 11, "test");
    maven(
        project,
        11,
        MAVEN_REWRITE_PLUGIN,
        "-Drewrite.recipeArtifactCoordinates=org.testng:testng-rewrite:" + VERSION,
        "-Drewrite.activeRecipes=org.testng.rewrite.MigrateToTestNG8");
    checkConverter(project, "", "pom.xml");
    assertThat(read(project, "pom.xml"))
        .contains("<maven.compiler.release>11</maven.compiler.release>")
        .doesNotContain("7.13.0")
        .contains("testng-script");
    // Keep production bytecode on Java 11 while compiling and running tests on Java 21.
    replace(
        project,
        "pom.xml",
        "<maven.compiler.release>11</maven.compiler.release>",
        "<maven.compiler.release>11</maven.compiler.release>\n"
            + "    <maven.compiler.testRelease>21</maven.compiler.testRelease>");
    maven(project, 21, "clean", "test");
    assertTestClasses(project, 1);
    assertThat(classMajorVersion(project.resolve("target/classes/consumer/Greeting.class")))
        .isEqualTo(55);
    assertThat(classMajorVersion(project.resolve("target/test-classes/consumer/ScriptTest.class")))
        .isEqualTo(65);
  }

  @Test
  public void aGradleKotlinProjectMigratesToJava21AndTestNG8() throws Exception {
    Path project = copy("gradle-kotlin", "gradle-kotlin-java21");
    addConverter(project, "converter");
    copyWrapper(project, "");
    gradle(project, 17, "test");

    String testngRewriteDep =
        "rewrite(\"org.testng:testng-rewrite:${providers.gradleProperty(\"testngVersion\").get()}\")";
    String java21Dep =
        "rewrite(\"org.openrewrite.recipe:rewrite-migrate-java:" + MIGRATE_JAVA_VERSION + "\")";
    replace(project, "build.gradle.kts", testngRewriteDep, java21Dep);
    replace(
        project,
        "build.gradle.kts",
        "activeRecipe(\"org.testng.rewrite.MigrateToTestNG8\")",
        "activeRecipe(\"org.openrewrite.java.migrate.UpgradeToJava21\")");
    gradle(project, 17, "rewriteRun", "--no-parallel");
    assertThat(read(project, "build.gradle.kts"))
        .contains("JavaLanguageVersion.of(21)")
        .doesNotContain("JavaLanguageVersion.of(17)");
    assertThat(read(project, "gradle/libs.versions.toml")).contains("shared = \"7.13.0\"");

    replace(project, "build.gradle.kts", java21Dep, testngRewriteDep);
    replace(
        project,
        "build.gradle.kts",
        "activeRecipe(\"org.openrewrite.java.migrate.UpgradeToJava21\")",
        "activeRecipe(\"org.testng.rewrite.MigrateToTestNG8\")");
    gradle(project, 21, "rewriteRun", "--no-parallel");
    checkConverter(project, "converter", "converter/build.gradle.kts");

    assertThat(read(project, "gradle/libs.versions.toml"))
        .contains("shared = \"7.13.0\"")
        .contains("testng = { module = \"org.testng:testng\", version = \"" + VERSION + "\" }");
    assertThat(read(project, "compile-only/build.gradle.kts"))
        .contains("testCompileOnly(\"org.assertj:assertj-core:")
        .contains("testRuntimeOnly(\"org.assertj:assertj-core:");
    assertThat(read(project, "runtime-only/build.gradle.kts"))
        .contains("testImplementation(\"org.assertj:assertj-core:");
    assertThat(read(project, "library-parameters/build.gradle.kts"))
        .contains("testImplementation(\"org.jcommander:jcommander:");
    gradle(project, 21, "test");
    assertTestClasses(project, 11);
    assertThat(
            classMajorVersion(
                project.resolve("hiding/build/classes/java/main/consumer/Hidden.class")))
        .isEqualTo(65);

    Map<String, String> beforeSecondTestngRun = snapshot(project);
    gradle(project, 21, "rewriteRun", "--no-parallel");
    assertThat(snapshot(project)).isEqualTo(beforeSecondTestngRun);

    replace(project, "build.gradle.kts", testngRewriteDep, java21Dep);
    replace(
        project,
        "build.gradle.kts",
        "activeRecipe(\"org.testng.rewrite.MigrateToTestNG8\")",
        "activeRecipe(\"org.openrewrite.java.migrate.UpgradeToJava21\")");
    Map<String, String> beforeSecondJavaRun = snapshot(project);
    gradle(project, 21, "rewriteRun", "--no-parallel");
    assertThat(snapshot(project)).isEqualTo(beforeSecondJavaRun);
  }

  @Test
  public void aGradleGroovyProjectMigratesToJava21AndTestNG8() throws Exception {
    Path project = copy("gradle-groovy", "gradle-groovy-java21");
    addConverter(project, "");
    copyWrapper(project, "8.14.3");
    gradle(project, 11, "test");

    String testngRewriteDep =
        "rewrite \"org.testng:testng-rewrite:${providers.gradleProperty('testngVersion').get()}\"";
    String java21Dep =
        "rewrite 'org.openrewrite.recipe:rewrite-migrate-java:" + MIGRATE_JAVA_VERSION + "'";
    replace(project, "main.gradle", testngRewriteDep, java21Dep);
    replace(
        project,
        "main.gradle",
        "activeRecipe('org.testng.rewrite.MigrateToTestNG8')",
        "activeRecipe('org.openrewrite.java.migrate.UpgradeToJava21')");
    gradle(project, 11, "rewriteRun", "--no-parallel");
    assertThat(read(project, "main.gradle"))
        .contains("JavaVersion.VERSION_21")
        .doesNotContain("VERSION_11")
        .contains("org.testng:testng:7.13.0");

    replace(project, "main.gradle", java21Dep, testngRewriteDep);
    replace(
        project,
        "main.gradle",
        "activeRecipe('org.openrewrite.java.migrate.UpgradeToJava21')",
        "activeRecipe('org.testng.rewrite.MigrateToTestNG8')");
    gradle(project, 21, "rewriteRun", "--no-parallel");
    checkConverter(project, "", "main.gradle");
    assertThat(read(project, "main.gradle"))
        .contains("testImplementation 'org.testng:testng:" + VERSION + "'")
        .contains("testImplementation('org.testng:testng-yaml:" + VERSION + "')")
        .contains("org.testng:testng-cli:" + VERSION)
        .doesNotContain("requireCapability");
    gradle(project, 21, "test");
    assertTestClasses(project, 2);

    Map<String, String> beforeSecondTestngRun = snapshot(project);
    gradle(project, 21, "rewriteRun", "--no-parallel");
    assertThat(snapshot(project)).isEqualTo(beforeSecondTestngRun);

    replace(project, "main.gradle", testngRewriteDep, java21Dep);
    replace(
        project,
        "main.gradle",
        "activeRecipe('org.testng.rewrite.MigrateToTestNG8')",
        "activeRecipe('org.openrewrite.java.migrate.UpgradeToJava21')");
    Map<String, String> beforeSecondJavaRun = snapshot(project);
    gradle(project, 21, "rewriteRun", "--no-parallel");
    assertThat(snapshot(project)).isEqualTo(beforeSecondJavaRun);
  }

  @Test
  public void aMavenProjectMigratesToJava21AndTestNG8() throws Exception {
    Path project = copy("maven", "maven-java21");
    addConverter(project, "");
    maven(project, 11, "test");

    maven(
        project,
        11,
        MAVEN_REWRITE_PLUGIN,
        "-Drewrite.recipeArtifactCoordinates=org.openrewrite.recipe:rewrite-migrate-java:"
            + MIGRATE_JAVA_VERSION,
        "-Drewrite.activeRecipes=org.openrewrite.java.migrate.UpgradeToJava21");
    assertThat(read(project, "pom.xml"))
        .contains("<maven.compiler.release>21</maven.compiler.release>")
        .contains("<version>7.13.0</version>");

    maven(
        project,
        21,
        MAVEN_REWRITE_PLUGIN,
        "-Drewrite.recipeArtifactCoordinates=org.testng:testng-rewrite:" + VERSION,
        "-Drewrite.activeRecipes=org.testng.rewrite.MigrateToTestNG8");
    checkConverter(project, "", "pom.xml");
    assertThat(read(project, "pom.xml"))
        .contains("<maven.compiler.release>21</maven.compiler.release>")
        .doesNotContain("7.13.0")
        .contains("testng-script");
    maven(project, 21, "clean", "test");
    assertTestClasses(project, 1);
    assertThat(classMajorVersion(project.resolve("target/classes/consumer/Greeting.class")))
        .isEqualTo(65);
    assertThat(classMajorVersion(project.resolve("target/test-classes/consumer/ScriptTest.class")))
        .isEqualTo(65);

    Map<String, String> beforeSecondRun = snapshot(project);
    maven(
        project,
        21,
        MAVEN_REWRITE_PLUGIN,
        "-Drewrite.recipeArtifactCoordinates=org.openrewrite.recipe:rewrite-migrate-java:"
            + MIGRATE_JAVA_VERSION,
        "-Drewrite.activeRecipes=org.openrewrite.java.migrate.UpgradeToJava21");
    maven(
        project,
        21,
        MAVEN_REWRITE_PLUGIN,
        "-Drewrite.recipeArtifactCoordinates=org.testng:testng-rewrite:" + VERSION,
        "-Drewrite.activeRecipes=org.testng.rewrite.MigrateToTestNG8");
    assertThat(snapshot(project)).isEqualTo(beforeSecondRun);
  }

  private static void gradle(Path project, int java, String... arguments) throws Exception {
    List<String> command = new ArrayList<>(List.of(project.resolve("gradlew").toString()));
    command.addAll(List.of(arguments));
    command.add("--no-daemon");
    command.add("--console=plain");
    command.add("-Dorg.gradle.jvmargs=-Xmx2g");
    command.add("-Porg.gradle.java.installations.paths=" + javaHome(17) + "," + javaHome(21));
    command.add("-PtestngVersion=" + VERSION);
    command.add("-PtestngRepositories=" + System.getProperty("testng.rewrite.repositories"));
    run(project, java, command);
  }

  private static void maven(Path project, int java, String... arguments) throws Exception {
    List<String> command = new ArrayList<>(List.of("mvn", "--batch-mode"));
    command.addAll(List.of(arguments));
    // Not the repository of the user: it could hold another build of the same version.
    command.add("-Dmaven.repo.local=" + WORK.resolve("maven-repository"));
    command.add(
        "-DtestngRepository=" + Path.of(System.getProperty("testng.rewrite.testng8")).toUri());
    run(project, java, command);
  }

  private static void run(Path project, int java, List<String> command) throws Exception {
    Path log = project.resolve("build.log");
    ProcessBuilder builder =
        new ProcessBuilder(command)
            .directory(project.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile());
    builder.environment().put("JAVA_HOME", javaHome(java));
    Process process = builder.start();
    boolean ended = process.waitFor(15, TimeUnit.MINUTES);
    if (!ended) {
      process.destroyForcibly().waitFor();
    }
    assertThat(ended && process.exitValue() == 0)
        .as("%s with Java %s%n%s", command, java, Files.readString(log, UTF_8))
        .isTrue();
  }

  private static String javaHome(int version) {
    return System.getProperty("testng.rewrite.java" + version);
  }

  private static Path copy(String name) throws Exception {
    return copy(name, name);
  }

  private static Path copy(String sourceName, String targetName) throws Exception {
    Path source = Path.of(ConsumerBuildTest.class.getResource("/consumers/" + sourceName).toURI());
    Path target = WORK.resolve(targetName);
    Files.walkFileTree(
        source,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
              throws IOException {
            Path copy = target.resolve(source.relativize(file));
            Files.createDirectories(copy.getParent());
            Files.copy(file, copy);
            return FileVisitResult.CONTINUE;
          }
        });
    // OpenRewrite skips the files that Git ignores, and the repository of TestNG ignores this
    // directory.
    assertThat(new ProcessBuilder("git", "init", target.toString()).start().waitFor()).isZero();
    return target;
  }

  private static void addConverter(Path project, String module) throws Exception {
    Path test = converter(project, module);
    Files.createDirectories(test.getParent());
    Files.copy(Path.of(ConsumerBuildTest.class.getResource("/ConverterTest.java").toURI()), test);
  }

  /**
   * Without a version of testng-cli-jcommander, the migrated test does not compile. The comment
   * tells the user why, and this method then deletes the test, so that the other ones can run.
   */
  private static void checkConverter(Path project, String module, String build) throws IOException {
    Path test = converter(project, module);
    assertThat(test)
        .content(UTF_8)
        .contains("import org.testng.cli.jcommander.Converter;")
        .doesNotContain("import org.testng.Converter;");
    if (CLI_JCOMMANDER.isEmpty()) {
      assertThat(test)
          .content(UTF_8)
          .contains("TODO TestNG 8: add the dependency org.testng:testng-cli-jcommander");
      assertThat(read(project, build)).doesNotContain("testng-cli-jcommander");
      Files.delete(test);
    } else {
      assertThat(test).content(UTF_8).doesNotContain("TODO");
      assertThat(read(project, build)).contains("testng-cli-jcommander", CLI_JCOMMANDER);
    }
  }

  private static Path converter(Path project, String module) {
    return project.resolve(module).resolve("src/test/java/consumer/ConverterTest.java");
  }

  /** The converter test is one more class, when it can run. */
  private static void assertTestClasses(Path project, int otherClasses) throws IOException {
    assertThat(testClasses(project))
        .hasSize(CLI_JCOMMANDER.isEmpty() ? otherClasses : otherClasses + 1);
  }

  private static void copyWrapper(Path project, String version) throws IOException {
    Path root = Path.of(System.getProperty("testng.rewrite.root"));
    Files.createDirectories(project.resolve("gradle/wrapper"));
    for (String file :
        List.of(
            "gradlew",
            "gradle/wrapper/gradle-wrapper.jar",
            "gradle/wrapper/gradle-wrapper.properties")) {
      Files.copy(root.resolve(file), project.resolve(file), StandardCopyOption.COPY_ATTRIBUTES);
    }
    if (!version.isEmpty()) {
      Files.writeString(
          project.resolve("gradle/wrapper/gradle-wrapper.properties"),
          "distributionBase=GRADLE_USER_HOME\ndistributionPath=wrapper/dists\n"
              + "zipStoreBase=GRADLE_USER_HOME\nzipStorePath=wrapper/dists\n"
              + "distributionUrl=https\\://services.gradle.org/distributions/gradle-"
              + version
              + "-bin.zip\n");
    }
  }

  private static String read(Path project, String file) throws IOException {
    return Files.readString(project.resolve(file), UTF_8);
  }

  private static void replace(Path project, String file, String before, String after)
      throws IOException {
    String text = read(project, file);
    assertThat(text).contains(before);
    Files.writeString(project.resolve(file), text.replace(before, after), UTF_8);
  }

  /** The classes that the last run has a report for. */
  private static List<String> testClasses(Path project) throws IOException {
    try (Stream<Path> files = Files.walk(project)) {
      return files
          .map(file -> file.getFileName().toString())
          .filter(name -> name.matches("TEST-consumer\\..*\\.xml"))
          // For a run of one class, Surefire and TestNG each write a report with this name.
          .distinct()
          .collect(Collectors.toList());
    }
  }

  private static int classMajorVersion(Path classFile) throws IOException {
    byte[] bytes = Files.readAllBytes(classFile);
    return ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
  }

  private static Map<String, String> snapshot(Path project) throws IOException {
    Map<String, String> files = new TreeMap<>();
    try (Stream<Path> walk = Files.walk(project)) {
      walk.filter(Files::isRegularFile)
          .filter(
              path -> {
                String rel = project.relativize(path).toString().replace('\\', '/');
                return !rel.equals("build.log")
                    && !rel.endsWith(".jar")
                    && !rel.startsWith(".git/")
                    && !rel.startsWith(".gradle/")
                    && !rel.startsWith("build/")
                    && !rel.startsWith("target/")
                    && !rel.startsWith(".kotlin/")
                    && !rel.contains("/build/")
                    && !rel.contains("/.gradle/")
                    && !rel.contains("/.kotlin/")
                    && !rel.contains("/target/");
              })
          .forEach(
              path -> {
                try {
                  files.put(
                      project.relativize(path).toString().replace('\\', '/'),
                      Files.readString(path, UTF_8));
                } catch (IOException e) {
                  throw new UncheckedIOException(e);
                }
              });
    }
    return files;
  }
}
