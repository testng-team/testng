package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.testng.annotations.Test;

/**
 * GITHUB-3771. A project on the module path that used 7.12.0 keeps its {@code module-info.java}
 * ({@code requires org.testng;}) and its imports.
 *
 * <p>The consumer is a named module compiled here against the jars a build resolves for
 * org.testng:testng (the published jar and its runtime dependencies), then run by TestNG in a child
 * JVM where every one of those jars is a module. A second jar holding classes of {@code org.testng}
 * or {@code org.testng.internal}, as testng-asserts does, fails both steps as a split package.
 */
public class ModulePathConsumerTest {

  private static final String MODULE = "com.example.consumer";

  @Test(description = "GITHUB-3771")
  public void aNamedModuleRunsItsTestsAgainstThePublishedJars() throws Exception {
    String modulePath =
        Objects.requireNonNull(
            System.getProperty("testng.modulePath"),
            "the build passes the runtime classpath of org.testng:testng as testng.modulePath");
    Path work = Files.createTempDirectory("module-path-consumer");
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
    Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
    String output;
    try (InputStream in = process.getInputStream()) {
      output =
          new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))
              .lines()
              .collect(Collectors.joining(System.lineSeparator()));
    }
    assertThat(process.waitFor(2, TimeUnit.MINUTES)).as("the child JVM finished").isTrue();
    assertThat(process.exitValue()).as("TestNG on the module path:%n%s", output).isZero();
    assertThat(output)
        .contains("RAN IN " + MODULE + " WITH org.testng")
        .contains("Total tests run: 1, Passes: 1, Failures: 0, Skips: 0");
  }

  private static void write(Path file, String... lines) throws IOException {
    Files.createDirectories(file.getParent());
    Files.write(file, Arrays.asList(lines), StandardCharsets.UTF_8);
  }
}
