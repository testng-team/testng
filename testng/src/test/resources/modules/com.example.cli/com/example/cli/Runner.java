package com.example.cli;

import java.util.Iterator;
import java.util.List;
import org.testng.TestNGException;
import org.testng.cli.AbstractCliRunner;
import org.testng.cli.CliOptions;

/** A command line runner of another project, with its own parser. */
public class Runner extends AbstractCliRunner {

  public static void main(String[] args) {
    Runner runner = new Runner();
    int status;
    try {
      status = runner.run(args, null).getStatus();
    } catch (TestNGException ex) {
      System.err.println(ex.getMessage());
      runner.usage();
      status = 1;
    }
    System.exit(status);
  }

  @Override
  protected CliOptions parse(String[] argv) {
    CliOptions options = new CliOptions();
    Iterator<String> args = List.of(argv).iterator();
    while (args.hasNext()) {
      String arg = args.next();
      switch (arg) {
        case CliOptions.OUTPUT_DIRECTORY -> options.outputDirectory = args.next();
        case CliOptions.TEST_CLASS -> options.testClass = args.next();
        default -> options.suiteFiles.add(arg);
      }
    }
    return options;
  }

  @Override
  public void usage() {
    System.out.println("USAGE FROM " + getClass().getName());
  }
}
