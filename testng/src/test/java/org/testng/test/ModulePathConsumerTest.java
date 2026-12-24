package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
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
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.testng.annotations.Test;

/**
 * GITHUB-3771. A project on the module path that used 7.12.0 keeps its {@code module-info.java}
 * ({@code requires org.testng;}).
 *
 * <p>The consumer is a named module. The test compiles it against the jars that a build resolves
 * for {@code org.testng:testng-cli} and {@code org.testng:testng-yaml}: those jars, the published
 * {@code testng.jar} and their runtime dependencies. Then TestNG runs it in a child JVM, by its
 * class name and from a YAML suite, with every one of those jars as a module. The consumer uses no
 * TestNG assertion: testng-asserts also has classes of {@code org.testng} and {@code
 * org.testng.internal}, so on the module path it fails both steps as a split package. GITHUB-3456
 * tracks the solution.
 */
public class ModulePathConsumerTest {

  private static final String MODULE = "com.example.consumer";

  @Test(description = "GITHUB-3771")
  public void aNamedModuleRunsItsTestsAgainstThePublishedJars() throws Exception {
    String modulePath =
        Objects.requireNonNull(
                System.getProperty("testng.modulePath"),
                "the build passes the runtime classpath of org.testng:testng-cli as testng.modulePath")
            + File.pathSeparator
            + Objects.requireNonNull(
                System.getProperty("testng.yamlPath"),
                "the build passes the runtime classpath of org.testng:testng-yaml as testng.yamlPath");
    Path work = Files.createTempDirectory("module-path-consumer");
    try {
      runConsumer(modulePath, work);
    } finally {
      // The assertion messages carry the compiler output and the child log, so nothing in the
      // folder is needed after a failure.
      deleteRecursively(work);
    }
  }

  private static void runConsumer(String modulePath, Path work) throws Exception {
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

    runTestNG(modulePath, work, "-testclass", "com.example.consumer.ConsumerTest");

    // ServiceLoader finds the parser in the module org.testng.yaml.
    Path suite = work.resolve("suite.yaml");
    write(
        suite,
        "name: yaml-suite",
        "tests:",
        "  - name: yaml-test",
        "    classes:",
        "      - com.example.consumer.ConsumerTest");
    runTestNG(modulePath, work, suite.toString());
  }

  private static void runTestNG(String modulePath, Path work, String... arguments)
      throws Exception {
    List<String> command = new ArrayList<>();
    command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(
        Arrays.asList(
            "--module-path",
            modulePath + File.pathSeparator + work.resolve("classes").resolve(MODULE),
            "--add-modules",
            "ALL-MODULE-PATH",
            "--module",
            "org.testng.cli/org.testng.cli.jcommander.JCommanderCliRunner",
            "-d",
            work.resolve("test-output").toString()));
    command.addAll(Arrays.asList(arguments));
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
    assertThat(process.exitValue()).as("TestNG on the module path:%n%s", output).isZero();
    assertThat(output)
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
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
