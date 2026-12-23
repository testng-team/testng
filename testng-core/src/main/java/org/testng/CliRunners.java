package org.testng;

import java.util.Iterator;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import org.jspecify.annotations.Nullable;
import org.testng.log4testng.Logger;

/**
 * Finds the {@link ITestNGCliRunner} that prints the command line usage text.
 *
 * <p><b>Note</b>: This class is for the use of TestNG only. It is not part of the public API.
 */
final class CliRunners {

  private static final Logger LOGGER = Logger.getLogger(CliRunners.class);

  private static volatile @Nullable ITestNGCliRunner cached;

  private CliRunners() {}

  /**
   * Finds the installed runner.
   *
   * <p>This method first searches the class loader that loaded {@link ITestNGCliRunner}. If that
   * class loader has no runner, it searches the context class loader of the current thread. It
   * keeps the first runner that it finds, and returns it on later calls.
   *
   * @return the runner, or {@code null} when there is none.
   */
  // Compare the class loaders with == on purpose. The second search is useful only when the context
  // class loader is a different object from the first one.
  @SuppressWarnings("ReferenceEquality")
  static @Nullable ITestNGCliRunner find() {
    ITestNGCliRunner local = cached;
    if (local != null) {
      return local;
    }
    // Search the class loader that loaded ITestNGCliRunner first. On a plain class path, this is
    // the application class loader. In OSGi, it is the class loader of the testng.jar bundle. That
    // bundle also holds the runner and its META-INF/services entry, so it works without SPI-Fly.
    ClassLoader owner = ITestNGCliRunner.class.getClassLoader();
    local = load(owner);
    if (local == null) {
      // Then search the context class loader. This helps when a parent class loader loaded TestNG,
      // but only a child class loader can see the runner.
      ClassLoader context = Thread.currentThread().getContextClassLoader();
      if (context != null && context != owner) {
        local = load(context);
      }
    }
    if (local != null) {
      // Keep a runner that was found, but do not keep a null. A runner can appear on a later call.
      // Also, a null from one thread must not replace a runner that another thread found.
      cached = local;
    }
    return local;
  }

  private static @Nullable ITestNGCliRunner load(ClassLoader loader) {
    try {
      Iterator<ITestNGCliRunner> it = ServiceLoader.load(ITestNGCliRunner.class, loader).iterator();
      if (!it.hasNext()) {
        return null;
      }
      ITestNGCliRunner runner = it.next();
      warnIfAnotherProviderFollows(it, runner);
      return runner;
    } catch (ServiceConfigurationError | RuntimeException | LinkageError ignored) {
      // A runner that fails to load is the same as no runner: the caller prints a short usage text.
      return null;
    }
  }

  /**
   * Logs a warning when the class loader has more than one runner.
   *
   * <p>This method looks at the next runner only to warn about it. If that look fails, the method
   * ignores the failure. The failure says nothing about the runner that was already found.
   */
  private static void warnIfAnotherProviderFollows(
      Iterator<ITestNGCliRunner> it, ITestNGCliRunner chosen) {
    boolean ambiguous;
    try {
      ambiguous = it.hasNext();
    } catch (ServiceConfigurationError | RuntimeException | LinkageError ignored) {
      return;
    }
    if (ambiguous) {
      LOGGER.warn(
          "Several "
              + ITestNGCliRunner.class.getName()
              + " implementations are on the classpath. Using "
              + chosen.getClass().getName()
              + ". Ordering is defined by the classloader and is not stable.");
    }
  }
}
