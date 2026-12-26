package org.testng.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.reporters.XMLReporter;
import org.testng.test.samples.PassAndFailSample;
import org.w3c.dom.Element;

/**
 * GITHUB-3025. The reporters live in the testng-reporters module. The core finds them in the
 * testng.jar that is published, and they find their resources there.
 */
public class ReportsFromShadedJarTest {

  @Test(description = "GITHUB-3025")
  public void aDefaultRunWritesEveryReport() throws Exception {
    assertThat(XMLReporter.class.getProtectionDomain().getCodeSource().getLocation())
        .as("the reporters and the core are loaded from the shaded jar")
        .isEqualTo(TestNG.class.getProtectionDomain().getCodeSource().getLocation())
        .asString()
        .endsWith(".jar");
    Path output = Files.createTempDirectory("shaded-jar-reports");

    TestNG testng = new TestNG();
    testng.setVerbose(0);
    testng.setOutputDirectory(output.toString());
    testng.setTestClasses(new Class<?>[] {PassAndFailSample.class});
    testng.run();

    assertThat(filesIn(output))
        .containsExactlyInAnyOrder(
            "Command line suite/Command line test.html",
            "Command line suite/Command line test.xml",
            "Command line suite/testng-failed.xml",
            "bullet_point.png",
            "collapseall.gif",
            "emailable-report.html",
            "failed.png",
            "index.html",
            "jquery.min.js",
            "junitreports/TEST-" + PassAndFailSample.class.getName() + ".xml",
            "navigator-bullet.png",
            "passed.png",
            "skipped.png",
            "testng-failed.xml",
            "testng-reports.css",
            "testng-reports.js",
            "testng-reports1.css",
            "testng-reports2.js",
            "testng-results.xml",
            "testng.css");
    Element results = rootOf(output.resolve("testng-results.xml"));
    assertThat(results.getAttribute("passed")).isEqualTo("1");
    assertThat(results.getAttribute("failed")).isEqualTo("1");
    Element junit =
        rootOf(output.resolve("junitreports/TEST-" + PassAndFailSample.class.getName() + ".xml"));
    assertThat(junit.getAttribute("tests")).isEqualTo("2");
    assertThat(junit.getAttribute("errors")).isEqualTo("1");
  }

  private static Element rootOf(Path xml) throws Exception {
    return DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(xml.toFile())
        .getDocumentElement();
  }

  private static Stream<String> filesIn(Path directory) throws IOException {
    try (Stream<Path> files = Files.walk(directory)) {
      return files.filter(Files::isRegularFile)
          .map(file -> directory.relativize(file).toString().replace('\\', '/')).toList().stream();
    }
  }
}
