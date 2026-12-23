package org.testng.test.osgi.embedded;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.test.osgi.embedded.OsgiFramework.SNAKEYAML;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG;
import static org.testng.test.osgi.embedded.OsgiFramework.TESTNG_YAML;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ServiceLoader;
import org.osgi.framework.Bundle;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * GITHUB-2736. YAML support is in the testng-yaml jar, a fragment of the TestNG bundle. TestNG
 * starts without it, and its class loader finds the parser once the fragment is attached.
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
    assertThat(parsers()).hasSize(1);
    Object parser = parsers().get(0);
    assertThat(parser.getClass().getName()).isEqualTo("org.testng.yaml.YamlParser");
    // Reading a suite needs every snakeyaml package that the fragment imports.
    Object suite =
        parser
            .getClass()
            .getMethod("parse", String.class, InputStream.class, boolean.class)
            .invoke(
                parser,
                "suite.yaml",
                new ByteArrayInputStream("name: fragment\n".getBytes(StandardCharsets.UTF_8)),
                false);
    assertThat(suite).extracting("name").isEqualTo("fragment");
  }

  private List<Object> parsers() throws ClassNotFoundException {
    Class<?> spi = testng.loadClass("org.testng.xml.ISuiteParser");
    return ServiceLoader.load(spi, spi.getClassLoader()).stream()
        .<Object>map(ServiceLoader.Provider::get)
        .toList();
  }
}
