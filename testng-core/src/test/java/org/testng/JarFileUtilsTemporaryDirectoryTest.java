package org.testng;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.testng.annotations.Test;
import org.testng.testhelper.JarCreator;
import test.TestHelper;

/** Runs in {@code testng-memory.xml}, because the JVM reads java.io.tmpdir only when it starts. */
public class JarFileUtilsTemporaryDirectoryTest {

  @Test
  public void aTemporaryDirectoryWithADotInItsPathIsAccepted()
      throws IOException, InterruptedException {
    Path directory = Path.of(requireNonNull(System.getProperty("java.io.tmpdir")), ".");
    TestHelper.ForkResult result =
        TestHelper.runTestNG(
            ExtractSuites.class,
            List.of("-Djava.io.tmpdir=" + directory),
            List.of(JarCreator.generateJar().getPath()));

    assertThat(result.exitStatus).as(result.stderr).isZero();
    assertThat(result.stdout).contains("Suites: 1");
  }

  public static class ExtractSuites {

    public static void main(String[] args) {
      JarFileUtils utils =
          new JarFileUtils(suites -> suites, "jarfileutils/testng-tests.xml", null);
      System.out.println("Suites: " + utils.extractSuitesFrom(Path.of(args[0])).size());
    }
  }
}
