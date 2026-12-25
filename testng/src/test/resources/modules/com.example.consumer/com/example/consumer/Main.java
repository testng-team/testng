package com.example.consumer;

import java.util.List;
import org.testng.TestNG;

/** Runs the suite files of the command line, or one test class when there is none. */
public class Main {

  public static void main(String[] args) {
    TestNG testng = new TestNG();
    testng.setOutputDirectory(System.getProperty("consumer.output"));
    if (args.length == 0) {
      testng.setTestClasses(new Class<?>[] {ListenedTest.class});
    } else {
      testng.setTestSuites(List.of(args));
    }
    testng.run();
    System.exit(testng.getStatus());
  }
}
