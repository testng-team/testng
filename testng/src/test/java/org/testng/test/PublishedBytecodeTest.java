package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.testng.TestNG;
import org.testng.annotations.Test;

/**
 * GITHUB-3652. The published jar runs on the oldest supported Java release. GITHUB-3197: it holds
 * no assertion class, because those are in testng-asserts.
 */
public class PublishedBytecodeTest {

  /** The class-file major version of Java N is N + 44. */
  private static final int MAJOR_VERSION_OFFSET = 44;

  @Test(description = "GITHUB-3652")
  public void noClassNeedsANewerJavaThanTheTarget() throws Exception {
    int target =
        Integer.parseInt(
            Objects.requireNonNull(
                System.getProperty("testng.targetJavaVersion"),
                "the build passes targetJavaVersion as testng.targetJavaVersion"));
    int expected = target + MAJOR_VERSION_OFFSET;
    File jar = new File(TestNG.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    assertThat(jar.getName()).as("TestNG is loaded from the shaded jar").endsWith(".jar");

    Map<String, Integer> versions = majorVersions(jar, target);

    assertThat(versions).containsEntry("org/testng/TestNG.class", expected);
    assertThat(versions.keySet())
        .as("the assertion classes are in testng-asserts")
        .noneMatch(name -> name.startsWith("org/testng/asserts/"))
        .noneMatch(name -> name.startsWith("org/testng/internal/junit/"))
        .doesNotContain(
            "org/testng/Assert.class",
            "org/testng/Assert$ThrowingRunnable.class",
            "org/testng/AssertJUnit.class",
            "org/testng/FileAssert.class",
            "org/testng/internal/EclipseInterface.class");
    assertThat(versions.keySet())
        .as("the command line classes are in testng-cli")
        .noneMatch(name -> name.startsWith("org/testng/cli/"))
        .doesNotContain("org/testng/Converter.class");
    assertThat(versions.keySet())
        .as("the code that runs scripts is in testng-script")
        .noneMatch(name -> name.startsWith("org/testng/script/"))
        .doesNotContain("org/testng/internal/ScriptMethodSelector.class");
    assertThat(versions.keySet())
        .as("the YAML classes are in testng-yaml")
        .noneMatch(name -> name.startsWith("org/testng/yaml/"))
        .noneMatch(name -> name.startsWith("org/testng/internal/Yaml"));
    assertThat(versions)
        .allSatisfy((name, major) -> assertThat(major).isLessThanOrEqualTo(expected));
  }

  private static Map<String, Integer> majorVersions(File file, int target) throws IOException {
    Map<String, Integer> versions = new TreeMap<>();
    try (JarFile jar = new JarFile(file)) {
      for (JarEntry entry : (Iterable<JarEntry>) jar.stream()::iterator) {
        String name = entry.getName();
        if (!name.endsWith(".class") || isForANewerJava(name, target)) {
          continue;
        }
        try (DataInputStream in = new DataInputStream(jar.getInputStream(entry))) {
          in.readInt(); // the magic number
          in.readUnsignedShort(); // the minor version
          versions.put(name, in.readUnsignedShort());
        }
      }
    }
    return versions;
  }

  /** Java N reads the entries under META-INF/versions/M only when M is not greater than N. */
  private static boolean isForANewerJava(String name, int target) {
    String prefix = "META-INF/versions/";
    return name.startsWith(prefix)
        && Integer.parseInt(name.substring(prefix.length(), name.indexOf('/', prefix.length())))
            > target;
  }
}
