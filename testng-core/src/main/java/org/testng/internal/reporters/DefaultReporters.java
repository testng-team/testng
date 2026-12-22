package org.testng.internal.reporters;

import java.util.List;
import java.util.ServiceLoader;
import org.testng.IReporter;
import org.testng.ITestListener;
import org.testng.log4testng.Logger;

/**
 * Supplies the default reporters that {@code testng-core} does not hold.
 *
 * <p>TestNG finds the implementations with {@link ServiceLoader}. The {@code testng-reporters}
 * module has the implementation for the HTML, XML and JUnit reports, and {@code testng.jar}
 * includes that module. Without it, a run still prints the results on the console and writes {@code
 * testng-failed.xml}.
 *
 * <p>This interface is for the use of TestNG only. To add a reporter of your own, register an
 * {@link org.testng.ITestNGListener} instead.
 */
public interface DefaultReporters {

  /**
   * Returns the reporters that run once, after all the suites. TestNG creates them with its object
   * factory and calls them in the order of the list.
   *
   * @param resultsPerSuite whether each suite gets a {@code testng-results.xml} of its own.
   * @return the reporter classes.
   */
  List<Class<? extends IReporter>> suiteReporters(boolean resultsPerSuite);

  /**
   * Creates the listeners that report one {@code <test>}. TestNG calls this method once for each
   * {@code <test>}, because these listeners keep the results of the {@code <test>} they report.
   *
   * @return new listeners.
   */
  List<ITestListener> testListeners();

  /**
   * Returns the implementations that TestNG found.
   *
   * @return the implementations, or an empty list when there is none.
   */
  static List<DefaultReporters> installed() {
    return Installed.PROVIDERS;
  }

  /** Searches for the implementations once, on the first use. */
  final class Installed {

    private static final List<DefaultReporters> PROVIDERS = load();

    private Installed() {}

    // Search the class loader that loaded TestNG, and not the context class loader. In OSGi, it is
    // the class loader of the testng.jar bundle, which also holds the implementation.
    private static List<DefaultReporters> load() {
      List<DefaultReporters> found =
          ServiceLoader.load(DefaultReporters.class, DefaultReporters.class.getClassLoader())
              .stream()
              .map(ServiceLoader.Provider::get)
              .toList();
      if (found.isEmpty()) {
        Logger.getLogger(DefaultReporters.class)
            .warn(
                "The HTML, XML and JUnit reports are not available: no implementation of "
                    + DefaultReporters.class.getName()
                    + " was found. The org.testng:testng jar has one. If TestNG was repackaged,"
                    + " keep its META-INF/services entry.");
      }
      return found;
    }
  }
}
