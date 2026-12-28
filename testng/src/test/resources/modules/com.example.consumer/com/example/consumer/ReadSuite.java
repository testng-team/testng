package com.example.consumer;

import java.io.IOException;
import org.testng.xml.SuiteFileReader;
import org.testng.xml.XmlSuite;

/** Reads the suite file of the command line, and prints it and its child suites as XML. */
public class ReadSuite {

  public static void main(String[] args) throws IOException {
    print(SuiteFileReader.read(args[0], false));
  }

  private static void print(XmlSuite suite) {
    System.out.println(suite.toXml());
    suite.getChildSuites().forEach(ReadSuite::print);
  }
}
