package com.example.services;

import java.io.InputStream;
import java.util.List;
import org.testng.xml.ISuiteParser;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/** Reads a file with the extension {@code .names}. It gives a suite with one class. */
public class SuiteParser implements ISuiteParser {

  @Override
  public boolean accept(String fileName) {
    return fileName.endsWith(".names");
  }

  @Override
  public XmlSuite parse(String filePath, InputStream is, boolean loadClasses) {
    System.out.println("PARSER FROM " + getClass().getModule().getName());
    XmlSuite suite = new XmlSuite();
    XmlTest test = new XmlTest(suite);
    test.setXmlClasses(List.of(new XmlClass("com.example.consumer.ConsumerTest")));
    return suite;
  }
}
