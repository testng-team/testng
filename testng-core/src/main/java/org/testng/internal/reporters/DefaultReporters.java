package org.testng.internal.reporters;

import java.util.List;
import org.testng.IReporter;
import org.testng.ITestListener;
import org.testng.log4testng.Logger;

/**
 * Supplies the default reporters that {@code testng-core} does not hold.
 *
 * <p>The {@code testng-reporters} module has the one implementation, for the HTML, XML and JUnit
 * reports. {@code testng.jar} includes that module. Without it, a run still prints the results on
 * the console and writes {@code testng-failed.xml}.
 *
 * <p>This interface connects two modules of TestNG. It is not an extension point: TestNG loads the
 * implementation by its name and ignores any other one. To add a reporter of your own, register an
 * {@link org.testng.ITestNGListener}, such as an {@link IReporter}.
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
   * Returns the reporters of the {@code testng-reporters} module, or no reporter when that module
   * is absent.
   *
   * <p>TestNG looks for the module in one place: the class loader that defined this interface, and
   * the parents of that class loader. The two modules must therefore be on the same class path, or
   * in the same jar or OSGi bundle, as they are in {@code testng.jar}. TestNG does not search the
   * context class loader, so a reporter class always comes from the same TestNG as the core.
   *
   * <p>TestNG looks once and keeps the answer as long as that class loader lives. The classes that
   * a class loader can see do not change during a run, so a second search would give the same
   * answer. A module that is added later is not found.
   *
   * @return the reporters.
   */
  static DefaultReporters installed() {
    return Installed.REPORTERS;
  }

  /** Holds the answer of {@link #installed()}, which the first call computes. */
  final class Installed {

    private static final String IMPLEMENTATION = "org.testng.internal.reporters.BuiltInReporters";

    private static final DefaultReporters REPORTERS = load();

    private Installed() {}

    private static DefaultReporters load() {
      Class<?> implementation;
      try {
        implementation =
            Class.forName(IMPLEMENTATION, true, DefaultReporters.class.getClassLoader());
      } catch (ClassNotFoundException e) {
        Logger.getLogger(DefaultReporters.class)
            .warn(
                "The HTML, XML and JUnit reports are not available: "
                    + IMPLEMENTATION
                    + " was not found. The org.testng:testng jar includes it.");
        return new None();
      }
      try {
        return (DefaultReporters) implementation.getDeclaredConstructor().newInstance();
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException("Cannot create " + IMPLEMENTATION, e);
      }
    }
  }

  /** Supplies no reporter. */
  final class None implements DefaultReporters {

    private None() {}

    @Override
    public List<Class<? extends IReporter>> suiteReporters(boolean resultsPerSuite) {
      return List.of();
    }

    @Override
    public List<ITestListener> testListeners() {
      return List.of();
    }
  }
}
