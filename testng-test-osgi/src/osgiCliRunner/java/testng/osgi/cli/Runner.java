package testng.osgi.cli;

import org.testng.cli.AbstractCliRunner;
import org.testng.cli.CliOptions;

/** A command line runner of another project. Its command line is a list of test classes. */
public class Runner extends AbstractCliRunner {

  @Override
  protected CliOptions parse(String[] argv) {
    CliOptions options = new CliOptions();
    options.testClass = String.join(",", argv);
    options.useDefaultListeners = "false";
    return options;
  }

  @Override
  public void usage() {
    System.out.println("Usage: a list of test classes");
  }
}
