package org.testng.cli.jcommander;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.Parameter;
import com.beust.jcommander.ParameterException;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.testng.TestNGException;
import org.testng.xml.XmlSuite;
import org.testng.xml.internal.Parser;
import org.testng.yaml.Yaml;

/**
 * Convert XML files to YAML and vice versa.
 *
 * <p>The converter needs {@code org.testng:testng-yaml}, which {@code testng-cli} does not bring.
 * Add it next to {@code testng-cli}.
 *
 * <p>Moved out of the {@code org.testng} package in 7.13, when the command line front end was
 * extracted from {@code testng-core}.
 *
 * @author cbeust
 */
public class Converter {

  // Pre-seeded rather than left null: JCommander reuses a main parameter list it finds in place
  // and clears it before the first value, so the empty list changes nothing -- and `required` is
  // enforced from the parameter description, not from this field being null.
  @Parameter(description = "file1 [file2 file3...]", required = true)
  private List<String> m_files = new ArrayList<>();

  @Parameter(names = "-d", description = "The directory where the file(s) will be created")
  private String m_outputDirectory = ".";

  public static void main(String[] args) throws IOException {
    Converter c = new Converter();
    c.run(args);
  }

  private void findAllSuites(Collection<XmlSuite> suites, Set<XmlSuite> result) {
    for (XmlSuite s : suites) {
      result.add(s);
      for (XmlSuite xs : s.getChildSuites()) {
        findAllSuites(Collections.singletonList(xs), result);
      }
    }
  }

  private void run(String[] args) throws IOException {
    JCommander jc = new JCommander(this);
    try {
      jc.parse(args);
      File f = new File(m_outputDirectory);
      if (!f.exists()) {
        f.mkdir();
      }

      for (String file : m_files) {
        Set<XmlSuite> allSuites = new HashSet<>();
        Parser parser = new Parser(file);
        parser.setLoadClasses(false); // we might not have these classes on the classpath
        findAllSuites(parser.parse(), allSuites);

        for (XmlSuite suite : allSuites) {
          // Every suite here was read from a file the converter was given, and both parsers set
          // the name: TestNGContentHandler for XML, Yaml for YAML.
          String fileName =
              Objects.requireNonNull(suite.getFileName(), "a parsed suite names its file");
          int ind = fileName.lastIndexOf(".");
          String bn = fileName.substring(0, ind);
          int ind2 = bn.lastIndexOf(File.separatorChar);
          String baseName = bn.substring(ind2 + 1);

          if (file.endsWith(".xml")) {
            File newFile = new File(m_outputDirectory, baseName + ".yaml");
            writeFile(newFile, toYaml(suite));
          } else if (file.endsWith(".yaml") || file.endsWith(".yml")) {
            File newFile = new File(m_outputDirectory, baseName + ".xml");
            writeFile(newFile, suite.toXml());
          } else {
            throw new TestNGException("Unknown file type:" + file);
          }
        }
      }
    } catch (ParameterException ex) {
      System.out.println("Error: " + ex.getMessage());
      jc.usage();
    }
  }

  private static String toYaml(XmlSuite suite) {
    try {
      return Yaml.toYaml(suite).toString();
    } catch (NoClassDefFoundError e) {
      throw new TestNGException(
          "Cannot convert a suite to YAML. Add the org.testng:testng-yaml dependency.", e);
    }
  }

  private void writeFile(File newFile, String content) throws IOException {
    try (FileWriter bw = new FileWriter(newFile)) {
      bw.write(content);
    }
    System.out.println("Wrote " + newFile);
  }
}
