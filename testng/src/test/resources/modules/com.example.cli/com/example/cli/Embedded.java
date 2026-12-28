package com.example.cli;

import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.cli.CliConfigurer;
import org.testng.cli.CliOptions;
import org.testng.cli.CliParseException;

/**
 * Configures a {@code TestNG} object that it created, with the command line options that its own
 * parser reads. It is also the test class to run.
 */
public class Embedded {

  public static void main(String[] args) {
    TestNG testng = new TestNG(false);
    testng.addListener(
        new ITestListener() {
          @Override
          public void onTestSuccess(ITestResult result) {
            System.out.println("PASSED " + result.getName());
          }
        });
    try {
      CliOptions options = parse(args);
      CliConfigurer.validate(options);
      CliConfigurer.configure(testng, options);
    } catch (CliParseException e) {
      System.out.println("REFUSED " + e.getMessage());
      return;
    }
    System.out.println("CONFIGURED");
    testng.run();
    System.out.println("STATUS " + testng.getStatus());
  }

  private static CliOptions parse(String[] args) {
    CliOptions options = new CliOptions();
    for (String arg : args) {
      String[] option = arg.split("=");
      switch (option[0]) {
        case "class" -> options.testClass = option[1];
        case "groups" -> options.groups = option[1];
        default -> throw new CliParseException("unknown option " + arg);
      }
    }
    return options;
  }

  @Test(groups = "fast")
  public void fast() {}

  @Test(groups = "slow")
  public void slow() {}
}
