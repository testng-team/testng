package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.testng.annotations.Test;

/**
 * GITHUB-3197. The published jar has no assertion classes. It runs tests without testng-asserts,
 * AssertJ and Byte Buddy. A consumer that adds testng-asserts to its class path uses the same
 * assertion classes as before.
 */
public class ClassPathConsumerTest {

  @Test(description = "GITHUB-3197")
  public void testngRunsTestsWithoutAnAssertionLibrary() throws Exception {
    String classPath = property("testng.modulePath");
    assertThat(classPath).doesNotContain("testng-asserts", "assertj-core", "byte-buddy");

    runConsumer(
        classPath,
        "import org.testng.annotations.Test;",
        "public class ConsumerTest {",
        "  @Test public void runs() {}",
        "}");
  }

  @Test(description = "GITHUB-3197")
  public void aConsumerAddsTheAssertions() throws Exception {
    runConsumer(
        property("testng.modulePath") + File.pathSeparator + property("testng.assertionsPath"),
        "import org.testng.Assert;",
        "import org.testng.annotations.Test;",
        "import org.testng.asserts.SoftAssert;",
        "public class ConsumerTest {",
        "  @Test public void assertionsResolve() {",
        "    Assert.assertEquals(1 + 1, 2);",
        "    Assert.assertThrows(AssertionError.class, () -> Assert.assertEquals(1, 2));",
        "    SoftAssert soft = new SoftAssert();",
        "    soft.assertTrue(true);",
        "    soft.assertAll();",
        "  }",
        "}");
  }

  /** A tool such as an IDE plugin reads suites without the command line and the test classes. */
  @Test(description = "GITHUB-4049")
  public void aToolReadsYamlAndXmlSuitesOfAProject() throws Exception {
    String classPath = property("testng.yamlPath");
    assertThat(classPath).contains("testng-yaml").doesNotContain("testng-cli", "jcommander");
    ConsumerModules modules = new ConsumerModules();
    try {
      Path classes = Files.createDirectories(modules.work().resolve("classes"));
      ConsumerModules.compileForTheClassPath(
          classPath,
          classes,
          ConsumerModules.source("com.example.consumer/com/example/consumer/ReadSuite.java"));
      Path folder = Files.createDirectories(modules.work().resolve("suites/nested"));
      Files.writeString(
          folder.resolve("child.yaml"),
          "name: child\ntests:\n  - name: kept\n    classes:\n      - not.Found\n");
      Path parent =
          Files.writeString(
              folder.resolveSibling("parent.xml"),
              "<suite name=\"parent\"><suite-files><suite-file path=\"nested/child.yaml\"/>"
                  + "</suite-files></suite>");

      ConsumerModules.Result result =
          modules.java(
              Path.of(System.getProperty("java.home")),
              List.of(
                  "-classpath",
                  classPath + File.pathSeparator + classes,
                  "com.example.consumer.ReadSuite",
                  parent.toString()));

      assertThat(result.exitCode()).as(result.output()).isZero();
      assertThat(result.output())
          .contains("name=\"parent\"", "name=\"child\"", "<class name=\"not.Found\"");
    } finally {
      modules.delete();
    }
  }

  /** Compiles the test class and runs it with TestNG in a child JVM, on the same class path. */
  private static void runConsumer(String classPath, String... testClass) throws Exception {
    Path work = Files.createTempDirectory("class-path-consumer");
    try {
      Path source = Files.write(work.resolve("ConsumerTest.java"), List.of(testClass));
      ConsumerModules.compileForTheClassPath(classPath, work, source);
      ConsumerModules.compileRunnerForTheClassPath(classPath, work);

      // The output goes to a file, so a child that hangs cannot block a read.
      Path log = work.resolve("child.log");
      Process process =
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                  "-classpath",
                  classPath + File.pathSeparator + work,
                  "com.example.cli.Runner",
                  "-d",
                  work.resolve("test-output").toString(),
                  "-testclass",
                  "ConsumerTest")
              .redirectErrorStream(true)
              .redirectOutput(log.toFile())
              .start();
      boolean finished = process.waitFor(2, TimeUnit.MINUTES);
      if (!finished) {
        process.destroyForcibly().waitFor(30, TimeUnit.SECONDS);
      }
      String output = Files.readString(log);
      assertThat(finished).as("the child JVM finished within 2 minutes:%n%s", output).isTrue();
      assertThat(process.exitValue()).as("TestNG on the class path:%n%s", output).isZero();
      assertThat(output).contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
    } finally {
      deleteRecursively(work);
    }
  }

  private static String property(String name) {
    return Objects.requireNonNull(System.getProperty(name), "the build passes " + name);
  }

  private static void deleteRecursively(Path directory) throws IOException {
    try (Stream<Path> paths = Files.walk(directory)) {
      for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
        Files.delete(path);
      }
    }
  }
}
