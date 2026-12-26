package org.testng.yaml;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.xml.ISuiteParser;
import org.testng.xml.XmlSuite;

public class YamlParser implements ISuiteParser {

  @Override
  public XmlSuite parse(String filePath, @Nullable InputStream is, boolean loadClasses)
      throws TestNGException {
    try {
      return Yaml.parse(filePath, is, loadClasses);
    } catch (IOException e) {
      throw new TestNGException(e);
    }
  }

  @Override
  public boolean accept(String fileName) {
    return hasFileScheme(fileName) && (fileName.endsWith(".yaml") || fileName.endsWith(".yml"));
  }

  /**
   * Same rule as the XML parser of TestNG. Its method is in a package that the {@code org.testng}
   * module does not export to this one.
   */
  private static boolean hasFileScheme(String fileName) {
    try {
      String scheme = URI.create(fileName).getScheme();
      return scheme == null || "file".equalsIgnoreCase(scheme);
    } catch (IllegalArgumentException e) {
      // The text is not a valid URI, for example a Windows path, so it is a file.
      return true;
    }
  }
}
