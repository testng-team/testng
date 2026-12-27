package com.example.consumer;

import java.io.IOException;
import org.testng.xml.SuiteFileReader;
import org.testng.xml.XmlSuite;

/** Reads the suite file of the command line, and prints it as XML. */
public class ReadSuite {

  public static void main(String[] args) throws IOException {
    XmlSuite suite = SuiteFileReader.read(args[0], false);
    System.out.println(suite.toXml());
  }
}
