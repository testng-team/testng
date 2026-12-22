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
 * ({@code requires org.testng;}) and its imports.
 *
 * <p>The consumer is a named module. The test compiles it against the jars that a build resolves
 * for {@code org.testng:testng-cli}: that jar, the published {@code testng.jar} and their runtime
 * dependencies. Then TestNG runs it in a child JVM, with every one of those jars as a module.
 *
 * <p>GITHUB-3197. testng-asserts also has classes of {@code org.testng} and {@code
 * org.testng.internal}. As a module of its own, it is a split package that both steps reject. A
 * consumer that uses the assertions therefore patches them into the module {@code org.testng}.
 */
public class ModulePathConsumerTest {

  private static final String MODULE = "com.example.consumer";

  @Test(description = "GITHUB-3771")
  public void aNamedModuleRunsItsTestsAgainstThePublishedJars() throws Exception {
    runConsumer(
        List.of(),
        "import org.testng.annotations.Test;",
        "public class ConsumerTest {",
        "  @Test public void runs() {",
        "    System.out.println(\"RAN IN \" + getClass().getModule().getName()",
        "        + \" WITH \" + Test.class.getModule().getName());",
        "  }",
        "}");
  }

  @Test(description = "GITHUB-3197")
  public void aNamedModuleUsesTheAssertionsThatItPatchesIntoTestng() throws Exception {
    String assertions =
        Objects.requireNonNull(
            System.getProperty("testng.assertionsPath"),
            "the build passes testng-asserts and its dependencies as testng.assertionsPath");
    runConsumer(
        List.of(assertions.split(File.pathSeparator, -1)),
        "import org.testng.Assert;",
        "import org.testng.annotations.Test;",
        "import org.testng.asserts.SoftAssert;",
        "public class ConsumerTest {",
        "  @Test public void assertionsResolve() {",
        "    Assert.assertEquals(1 + 1, 2);",
        "    SoftAssert soft = new SoftAssert();",
        "    soft.assertTrue(true);",
        "    soft.assertAll();",
        "    System.out.println(\"RAN IN \" + getClass().getModule().getName()",
        "        + \" WITH \" + Assert.class.getModule().getName());",
        "  }",
        "}");
  }

  /** Runs a consumer. {@code assertions} is empty, or testng-asserts and its dependencies. */
  private static void runConsumer(List<String> assertions, String... testClass) throws Exception {
    String testngPath =
        Objects.requireNonNull(
            System.getProperty("testng.modulePath"),
            "the build passes the runtime classpath of org.testng:testng-cli as testng.modulePath");
    String modulePath = testngPath;
    List<String> patch = new ArrayList<>();
    for (String jar : assertions) {
      if (new File(jar).getName().startsWith("testng-asserts-")) {
        patch.addAll(List.of("--patch-module", "org.testng=" + jar));
        // An automatic module exports the packages of its own jar, not those of a patch.
        patch.addAll(List.of("--add-exports", "org.testng/org.testng.asserts=" + MODULE));
      } else {
        modulePath += File.pathSeparator + jar;
      }
    }
    Path work = Files.createTempDirectory("module-path-consumer");
    try {
      runConsumer(modulePath, patch, work, testClass);
    } finally {
      // The assertion messages carry the compiler output and the child log, so nothing in the
      // folder is needed after a failure.
      deleteRecursively(work);
    }
  }

  private static void runConsumer(
      String modulePath, List<String> patch, Path work, String... testClass) throws Exception {
    Path sources = work.resolve("src").resolve(MODULE);
    write(
        sources.resolve("module-info.java"),
        "module " + MODULE + " {",
        "  requires org.testng;",
        "  opens com.example.consumer to org.testng;",
        "}");
    write(
        sources.resolve("com/example/consumer/ConsumerTest.java"),
        Stream.concat(Stream.of("package com.example.consumer;"), Stream.of(testClass))
            .toArray(String[]::new));

    Path classes = work.resolve("classes");
    JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
    List<String> javacArgs = new ArrayList<>(patch);
    javacArgs.addAll(
        List.of(
            "-d",
            classes.toString(),
            "--module-path",
            modulePath,
            "--module-source-path",
            work.resolve("src").toString(),
            "--module",
            MODULE));
    ByteArrayOutputStream compilerOutput = new ByteArrayOutputStream();
    int compiled =
        javac.run(null, compilerOutput, compilerOutput, javacArgs.toArray(new String[0]));
    assertThat(compiled)
        .as("javac of a module requiring org.testng:%n%s", compilerOutput.toString())
        .isZero();

    List<String> command = new ArrayList<>();
    command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(patch);
    command.addAll(
        Arrays.asList(
            "--module-path",
            modulePath + File.pathSeparator + classes.resolve(MODULE),
            "--add-modules",
            "ALL-MODULE-PATH",
            "--module",
            "org.testng/org.testng.TestNG",
            "-d",
            work.resolve("test-output").toString(),
            "-testclass",
            "com.example.consumer.ConsumerTest"));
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
