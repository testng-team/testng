package org.testng.cli;

import static java.util.Map.entry;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.xml.XmlSuite;

/**
 * A command line runner without a parsing library. The tests of this module use it to check how
 * TestNG runs with the options of a command line. It reads only the options that they need.
 */
public class TestCliRunner extends AbstractCliRunner {

  private static final Map<String, BiConsumer<CliOptions, String>> OPTIONS =
      Map.ofEntries(
          entry(CliOptions.LOG, (cli, value) -> cli.verbose = Integer.valueOf(value)),
          entry(CliOptions.VERBOSE, (cli, value) -> cli.verbose = Integer.valueOf(value)),
          entry(CliOptions.OUTPUT_DIRECTORY, (cli, value) -> cli.outputDirectory = value),
          entry(CliOptions.GROUPS, (cli, value) -> cli.groups = value),
          entry(CliOptions.EXCLUDED_GROUPS, (cli, value) -> cli.excludedGroups = value),
          entry(CliOptions.LISTENER, (cli, value) -> cli.listener = value),
          entry(CliOptions.LISTENER_COMPARATOR, (cli, value) -> cli.listenerComparator = value),
          entry(CliOptions.LISTENER_FACTORY, (cli, value) -> cli.listenerFactory = value),
          entry(CliOptions.USE_DEFAULT_LISTENERS, (cli, value) -> cli.useDefaultListeners = value),
          entry(CliOptions.METHOD_SELECTORS, (cli, value) -> cli.methodSelectors = value),
          entry(
              CliOptions.PARALLEL,
              (cli, value) -> cli.parallelMode = XmlSuite.ParallelMode.getValidParallel(value)),
          entry(CliOptions.CONFIG_FAILURE_POLICY, (cli, value) -> cli.configFailurePolicy = value),
          entry(CliOptions.REPORTER, (cli, value) -> cli.reporter = value),
          entry(CliOptions.TEST_CLASS, (cli, value) -> cli.testClass = value),
          entry(CliOptions.TEST_PACKAGES, (cli, value) -> cli.testPackages = value),
          entry(CliOptions.TEST_NAMES, (cli, value) -> cli.testNames = value),
          entry(CliOptions.TEST_JAR, (cli, value) -> cli.testJar = value),
          entry(
              CliOptions.THREAD_POOL_FACTORY_CLASS,
              (cli, value) -> cli.threadPoolFactoryClass = value),
          entry(
              CliOptions.SUITE_THREAD_POOL_SIZE,
              (cli, value) -> cli.suiteThreadPoolSize = Integer.valueOf(value)));

  /** The options without a value. */
  private static final Map<String, Consumer<CliOptions>> FLAGS =
      Map.of(
          CliOptions.FAIL_IF_ALL_TESTS_SKIPPED,
          cli -> cli.failIfAllTestsSkipped = true,
          CliOptions.OVERRIDE_INCLUDED_METHODS,
          cli -> cli.overrideIncludedMethods = true,
          CliOptions.PROPAGATE_DATA_PROVIDER_FAILURES_AS_TEST_FAILURE,
          cli -> cli.propagateDataProviderFailureAsTestFailure = true);

  /** Ends the JVM with the status of the run, as the {@code main} method of a runner does. */
  public static void main(String[] args) {
    int status;
    try {
      status = new TestCliRunner().run(args, null).getStatus();
    } catch (TestNGException ex) {
      new TestNG(false).reportRunFailure(ex);
      status = 1;
    }
    System.exit(status);
  }

  @Override
  protected CliOptions parse(String[] argv) {
    CliOptions cli = new CliOptions();
    Iterator<String> args = List.of(argv).iterator();
    while (args.hasNext()) {
      String arg = args.next();
      if (OPTIONS.containsKey(arg)) {
        OPTIONS.get(arg).accept(cli, args.next());
      } else if (FLAGS.containsKey(arg)) {
        FLAGS.get(arg).accept(cli);
      } else {
        // An option that is not above is then a suite file that does not exist, and the test fails.
        cli.suiteFiles.add(arg);
      }
    }
    return cli;
  }

  @Override
  public void usage() {
    System.out.println("Usage of " + getClass().getName());
  }
}
