package org.testng.xml;

import java.io.InputStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;

public class FakeHttpXmlParser implements ISuiteParser {
  @Override
  public boolean accept(String fileName) {
    return Stream.of("http", "db:", "x:").anyMatch(fileName::startsWith);
  }

  @Override
  public XmlSuite parse(String filePath, @Nullable InputStream is, boolean loadClasses)
      throws TestNGException {
    XmlSuite suite = new XmlSuite();
    suite.setName("fake_suite");
    return suite;
  }
}
