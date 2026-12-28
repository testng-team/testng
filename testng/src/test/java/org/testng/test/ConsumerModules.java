package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.ToolProvider;

/**
 * Compiles the modules of {@code src/test/resources/modules} against the published jars, and runs
 * them in a child JVM. Each folder there is a module, and has the name of the module.
 */
final class ConsumerModules {

  record Result(int exitCode, String output) {}

  private final Path work;

  ConsumerModules() throws IOException {
    work = Files.createTempDirectory("consumer-modules");
  }

  Path work() {
    return work;
  }

  /** The folder with the classes of a module that this object compiled. */
  Path classes(String module) {
    return work.resolve("classes").resolve(module);
  }

  /** The jars that the build passes in a system property. */
  static List<Path> jars(String property) {
    String value =
        Objects.requireNonNull(
            System.getProperty(property), "the build passes jars as " + property);
    return Stream.of(value.split(File.pathSeparator)).map(Path::of).toList();
  }

  static String path(List<Path> entries) {
    return entries.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
  }

  /** The folder that has the sources of each module. */
  private static Path sources() throws URISyntaxException {
    return Path.of(
        Objects.requireNonNull(ConsumerModules.class.getResource("/modules"), "the sources")
            .toURI());
  }

  /** A source file, by its path in the folder of the modules. */
  static Path source(String file) throws URISyntaxException {
    return sources().resolve(file);
  }

  /**
   * Compiles the command line runner of {@code com.example.cli} for the class path, and declares it
   * as a service.
   */
  static void compileRunnerForTheClassPath(String classPath, Path classes) throws Exception {
    Path source = source("com.example.cli/com/example/cli/Runner.java");
    compileForTheClassPath(classPath, classes, source);
    Path services = Files.createDirectories(classes.resolve("META-INF/services"));
    Files.writeString(services.resolve("org.testng.ITestNGCliRunner"), "com.example.cli.Runner\n");
  }

  static void compileForTheClassPath(String classPath, Path classes, Path source) {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    int exitCode =
        ToolProvider.getSystemJavaCompiler()
            .run(
                null,
                output,
                output,
                "-classpath",
                classPath,
                "-d",
                classes.toString(),
                source.toString());
    assertThat(exitCode).as("javac of %s:%n%s", source, output).isZero();
  }

  Result compile(List<Path> modulePath, String... modules) throws URISyntaxException {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    int exitCode =
        ToolProvider.getSystemJavaCompiler()
            .run(
                null,
                output,
                output,
                "-d",
                work.resolve("classes").toString(),
                "--module-path",
                path(modulePath),
                "--module-source-path",
                sources().toString(),
                "--module",
                String.join(",", modules));
    return new Result(exitCode, output.toString());
  }

  /** Compiles the modules, then starts a JVM with them and the jars on the module path. */
  Result compileAndRun(List<Path> modulePath, List<String> modules, List<String> launch)
      throws Exception {
    Result compiled = compile(modulePath, modules.toArray(new String[0]));
    assertThat(compiled.exitCode()).as("javac of %s:%n%s", modules, compiled.output()).isZero();

    List<Path> runtimePath = new ArrayList<>(modulePath);
    modules.forEach(module -> runtimePath.add(classes(module)));
    List<String> arguments = new ArrayList<>(List.of("--module-path", path(runtimePath)));
    arguments.addAll(launch);
    return java(Path.of(System.getProperty("java.home")), arguments);
  }

  /** Runs the {@code java} command of a JDK or of a linked image. */
  Result java(Path home, List<String> arguments) throws Exception {
    List<String> command =
        new ArrayList<>(List.of("-Dconsumer.output=" + work.resolve("test-output")));
    command.addAll(arguments);
    return execute(home.resolve("bin").resolve("java"), command);
  }

  Result execute(Path program, List<String> arguments) throws Exception {
    List<String> command = new ArrayList<>(List.of(program.toString()));
    command.addAll(arguments);
    // The output goes to a file, so a child that hangs cannot block a read: the wait below is
    // what bounds the test.
    Path log = Files.createTempFile(work, "child", ".log");
    Process process =
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    boolean finished = process.waitFor(2, TimeUnit.MINUTES);
    if (!finished) {
      process.destroyForcibly().waitFor(30, TimeUnit.SECONDS);
    }
    String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
    assertThat(finished).as("%s finished within 2 minutes:%n%s", program, output).isTrue();
    return new Result(process.exitValue(), output);
  }

  /**
   * The assertion messages carry the compiler output and the child log, so nothing in the folder is
   * needed after a failure.
   */
  void delete() throws IOException {
    try (Stream<Path> paths = Files.walk(work)) {
      for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
        // A linked image has read-only files, and Windows does not delete them.
        path.toFile().setWritable(true);
        Files.delete(path);
      }
    }
  }
}
