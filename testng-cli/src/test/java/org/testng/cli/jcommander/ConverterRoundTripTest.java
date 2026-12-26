package org.testng.cli.jcommander;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.testng.annotations.Test;
import org.testng.xml.XmlSuite;
import org.testng.xml.internal.Parser;

public class ConverterRoundTripTest {

  @Test(description = "GITHUB-3615")
  public void anXmlSuiteGoesToYamlAndBack() throws Exception {
    Path directory = Files.createTempDirectory("converter");
    Path input = directory.resolve("suite.xml");
    Files.writeString(
        input,
        "<!DOCTYPE suite SYSTEM \"https://testng.org/testng-1.0.dtd\">"
            + "<suite name=\"converted\"><test name=\"kept\"><classes>"
            + "<class name=\"example.NotOnTheClasspath\"/></classes></test></suite>");
    Path yamlDirectory = directory.resolve("yaml");
    Converter.main(new String[] {"-d", yamlDirectory.toString(), input.toString()});
    Path yaml = yamlDirectory.resolve("suite.yaml");
    assertThat(yaml).exists();

    Path xmlDirectory = directory.resolve("xml");
    Converter.main(new String[] {"-d", xmlDirectory.toString(), yaml.toString()});
    Parser parser = new Parser(xmlDirectory.resolve("suite.xml").toString());
    parser.setLoadClasses(false);
    List<XmlSuite> suites = parser.parseToList();
    assertThat(suites).hasSize(1);
    assertThat(suites.get(0).getName()).isEqualTo("converted");
    assertThat(suites.get(0).getTests().get(0).getName()).isEqualTo("kept");
    assertThat(suites.get(0).getTests().get(0).getXmlClasses().get(0).getName())
        .isEqualTo("example.NotOnTheClasspath");
  }

  @Test
  public void theOutputDirectoryIsCreatedWithItsParents() throws Exception {
    Path directory = Files.createTempDirectory("converter");
    Path input = directory.resolve("suite.yaml");
    Files.writeString(input, "name: converted\n");
    Path output = directory.resolve("missing").resolve("xml");

    Converter.main(new String[] {"-d", output.toString(), input.toString()});

    assertThat(output.resolve("suite.xml")).content().contains("converted");
  }
}
