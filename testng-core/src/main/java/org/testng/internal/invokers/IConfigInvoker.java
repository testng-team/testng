package org.testng.internal.invokers;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.ITestNGMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.IConfiguration;

/** Runs configuration methods, and records their failures and skips. */
public interface IConfigInvoker {

  /** The mark that leaves out no recorded failure. Each failure counts. */
  long NO_IGNORED_FAILURES = 0L;

  /**
   * Returns whether a recorded configuration failure applies to a test method. It is the same as
   * the other overload with no configuration method and {@link #NO_IGNORED_FAILURES}.
   *
   * @param testNGMethod the test method, or {@code null} when there is no current test method.
   * @param groups the groups of the method.
   * @param testClass the class of the method.
   * @param instance the test instance, or {@code null}.
   * @return {@code true} when a recorded failure or skip applies.
   */
  boolean hasConfigurationFailureFor(
      @Nullable ITestNGMethod testNGMethod,
      String[] groups,
      IClass testClass,
      @Nullable Object instance);

  /**
   * Returns whether a recorded configuration failure applies to a method. A mark can leave out some
   * of the failures.
   *
   * @param configMethod the configuration method to check, or {@code null} when the check is for a
   *     test method.
   * @param testNGMethod the current test method, or {@code null} when there is none, as for a
   *     before-class or before-suite method.
   * @param groups the groups of the method.
   * @param testClass the class of the method.
   * @param instance the test instance, or {@code null}.
   * @param ignoredFailureMark a value that {@link #currentFailureMark()} returned earlier. A
   *     failure that the current thread recorded up to that value does not count. A failure that
   *     another thread recorded counts. A failure of a suite method counts. {@link
   *     #NO_IGNORED_FAILURES} counts each failure.
   * @return {@code true} when a recorded failure or skip applies.
   */
  boolean hasConfigurationFailureFor(
      @Nullable ITestNGMethod configMethod,
      @Nullable ITestNGMethod testNGMethod,
      String[] groups,
      IClass testClass,
      @Nullable Object instance,
      long ignoredFailureMark);

  /**
   * Returns the current position of the record of configuration failures. Before each retry of a
   * failed test method, TestNG takes this mark and passes it back as {@code ignoredFailureMark}. So
   * a failure that the failed attempt recorded does not stop the retry. A failure during the retry
   * still counts.
   *
   * @return a mark to pass as {@code ignoredFailureMark}.
   */
  long currentFailureMark();

  /**
   * Runs the before-groups methods that are due before the test method in {@code arguments}.
   *
   * @param arguments the test method, its instance, its parameters and the group methods of the
   *     {@code <test>}.
   */
  void invokeBeforeGroupsConfigurations(GroupConfigMethodArguments arguments);

  /**
   * Runs the after-groups methods that are due after the test method in {@code arguments}.
   *
   * @param arguments the test method, its instance, its parameters and the group methods of the
   *     {@code <test>}.
   */
  void invokeAfterGroupsConfigurations(GroupConfigMethodArguments arguments);

  /**
   * Retires a test method that never runs from its groups, whatever its invocation count, and runs
   * the after-groups methods that are then due. A group none of whose test methods started gets no
   * after-groups method. See {@link ConfigurationGroupMethods#retireNotStarted}.
   *
   * @param testMethod the test method that never runs.
   * @param groupMethods the group methods of the {@code <test>}.
   * @param parameters the parameters of the test method.
   * @param instance the instance of the test method, or {@code null} when it does not exist, such
   *     as a lazy {@code @Factory} instance that was never created.
   */
  void invokeAfterGroupsConfigurationsOfNotStarted(
      ITestNGMethod testMethod,
      ConfigurationGroupMethods groupMethods,
      Map<String, String> parameters,
      @Nullable Object instance);

  /**
   * Runs the configuration methods in {@code arguments}, one after the other. A method that a
   * recorded failure applies to does not run, and its result is a skip. A method in an after role
   * with {@code alwaysRun = true} runs anyway, unless it depends on a method of this call that did
   * not pass.
   *
   * @param arguments the configuration methods, and the values that they run with.
   */
  void invokeConfigurations(ConfigMethodArguments arguments);

  /**
   * Returns the configuration of the TestNG run.
   *
   * @return the configuration.
   */
  IConfiguration getConfiguration();
}
