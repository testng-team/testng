package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.SNAKEYAML;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_YAML;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.ServiceLoader;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-2736. YAML support is in the testng-yaml jar, a fragment of the TestNG bundle. TestNG
 * starts without it, and reads YAML suites once the fragment is attached.
 */
public class YamlFragmentTest {
  private OsgiFramework framework;
  private Bundle testng;

  @BeforeClass
  public void startFrameworkWithTestngOnly() throws Exception {
    framework = OsgiFramework.start();
    testng = framework.installAndStart(TESTNG);
  }

  @AfterClass(alwaysRun = true)
  public void stopFramework() throws Exception {
    if (framework != null) {
      framework.close();
    }
  }

  @Test
  public void testngHasNoYamlParserOfItsOwn() throws Exception {
    assertThat(parsers()).isEmpty();
  }

  @Test(dependsOnMethods = "testngHasNoYamlParserOfItsOwn")
  public void theParserOfTheFragmentReadsASuite() throws Exception {
    framework.installAndStart(SNAKEYAML);
    framework.install(TESTNG_YAML);
    framework.refresh(testng);

    assertThat(testng.getState()).isEqualTo(Bundle.ACTIVE);
    assertThat(parsers()).containsExactly("org.testng.yaml.YamlParser");
    Path file = Files.createTempFile("fragment", ".yaml");
    try {
      Files.writeString(file, "name: fragment\n");
      assertThat(suiteNames(file)).containsExactly("fragment");
    } finally {
      Files.delete(file);
    }
  }

  /** Reads the file as a run does, with a context class loader that does not see the fragment. */
  private List<Object> suiteNames(Path file) throws Exception {
    Thread thread = Thread.currentThread();
    ClassLoader context = thread.getContextClassLoader();
    thread.setContextClassLoader(ClassLoader.getPlatformClassLoader());
    try {
      Class<?> type = testng.loadClass("org.testng.xml.internal.Parser");
      Object parser = type.getConstructor(String.class).newInstance(file.toString());
      List<Object> names = new ArrayList<>();
      for (Object suite : (Collection<?>) type.getMethod("parse").invoke(parser)) {
        names.add(suite.getClass().getMethod("getName").invoke(suite));
      }
      return names;
    } finally {
      thread.setContextClassLoader(context);
    }
  }

  private List<String> parsers() throws ClassNotFoundException {
    Class<?> spi = testng.loadClass("org.testng.xml.ISuiteParser");
    return ServiceLoader.load(spi, spi.getClassLoader()).stream()
        .map(provider -> provider.type().getName())
        .toList();
  }
}
