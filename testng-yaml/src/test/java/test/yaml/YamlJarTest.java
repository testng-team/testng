package test.yaml;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;

public class YamlJarTest {

  @Test
  public void aYamlSuiteOfAJarRunsAndItsCopiesAreDeleted() throws IOException {
    Path jarFile = Files.createTempFile("testng-yaml-suite", ".jar");
    try {
      try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jarFile))) {
        write(out, "suites/parent.yaml", "name: Parent\nsuiteFiles: [ child.yaml ]\n");
        write(
            out,
            "suites/child.yaml",
            "name: Child\ntests:\n  - name: T\n    classes:\n      - " + Sample.class.getName());
      }
      Recorder recorder = new Recorder();
      TestNG testng = new TestNG(false);
      testng.setTestJar(jarFile.toString());
      testng.setXmlPathInJar("suites/parent.yaml");
      testng.addListener(recorder);

      testng.run();

      assertThat(recorder.passed).containsExactly("passes");
      assertThat(recorder.copies)
          .extracting(copy -> requireNonNull(copy.getFileName()).toString())
          .containsExactlyInAnyOrder("parent.yaml", "child.yaml");
      // On Windows, nobody can delete a file that is still open.
      assertThat(recorder.copies).noneMatch(Files::exists);
    } finally {
      Files.delete(jarFile);
    }
  }

  private static void write(JarOutputStream out, String name, String content) throws IOException {
    out.putNextEntry(new JarEntry(name));
    out.write(content.getBytes(StandardCharsets.UTF_8));
    out.closeEntry();
  }

  public static class Sample {

    @Test
    public void passes() {}
  }

  private static class Recorder implements ISuiteListener, ITestListener {

    private final List<Path> copies = new ArrayList<>();
    private final List<String> passed = new ArrayList<>();

    @Override
    public void onStart(ISuite suite) {
      copies.add(Path.of(requireNonNull(suite.getXmlSuite().getFileName())));
    }

    @Override
    public void onTestSuccess(ITestResult result) {
      passed.add(result.getName());
    }
  }
}
