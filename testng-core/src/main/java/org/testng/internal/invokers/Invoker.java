package org.testng.internal.invokers;

import java.util.Collection;
import java.util.List;
import java.util.function.BiPredicate;
import org.testng.DataProviderHolder;
import org.testng.IClass;
import org.testng.IClassListener;
import org.testng.IConfigurationListener;
import org.testng.IInvokedMethodListener;
import org.testng.ISuiteRunnerListener;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.SuiteRunState;
import org.testng.internal.IConfiguration;
import org.testng.internal.ParameterResolverHolder;
import org.testng.internal.Utils;
import org.testng.internal.result.ITestResultNotifier;

/**
 * The {@link IInvoker} of a {@code <test>}. It makes one {@link ConfigInvoker} and one {@link
 * TestInvoker}, and gives the configuration invoker to the test invoker.
 */
public class Invoker implements IInvoker {

  /** Keeps a method that can run from the class. See {@link ITestNGMethod#canRunFromClass}. */
  static final BiPredicate<ITestNGMethod, IClass> CAN_RUN_FROM_CLASS =
      ITestNGMethod::canRunFromClass;
  /**
   * Keeps a method whose test class has the name of the class. When the class is {@code null}, it
   * keeps each method.
   */
  static final BiPredicate<ITestNGMethod, IClass> SAME_CLASS =
      (m, c) -> c == null || Utils.requireTestClassOf(m).getName().equals(c.getName());

  private final TestInvoker m_testInvoker;
  private final ConfigInvoker m_configInvoker;

  /**
   * Creates the invokers of a {@code <test>}.
   *
   * @param configuration the configuration of the TestNG run.
   * @param testContext the {@code <test>}.
   * @param notifier the object that keeps the results of the {@code <test>}.
   * @param state the state of the suite, which records a failed suite method.
   * @param skipFailedInvocationCounts whether a failure cancels the invocations still to run.
   * @param invokedMethodListeners the invoked-method listeners.
   * @param classListeners the class listeners.
   * @param holder the data provider listeners and interceptors.
   * @param parameterResolverHolder the parameter resolvers.
   * @param internalConfigurationListener the configuration listener of TestNG itself.
   * @param suiteRunner the suite runner.
   */
  public Invoker(
      IConfiguration configuration,
      ITestContext testContext,
      ITestResultNotifier notifier,
      SuiteRunState state,
      boolean skipFailedInvocationCounts,
      Collection<IInvokedMethodListener> invokedMethodListeners,
      List<IClassListener> classListeners,
      DataProviderHolder holder,
      ParameterResolverHolder parameterResolverHolder,
      IConfigurationListener internalConfigurationListener,
      ISuiteRunnerListener suiteRunner) {
    m_configInvoker =
        new ConfigInvoker(
            notifier,
            invokedMethodListeners,
            testContext,
            state,
            configuration,
            internalConfigurationListener,
            suiteRunner);
    m_testInvoker =
        new TestInvoker(
            notifier,
            testContext,
            state,
            configuration,
            invokedMethodListeners,
            holder,
            parameterResolverHolder,
            classListeners,
            skipFailedInvocationCounts,
            m_configInvoker,
            suiteRunner);
  }

  @Override
  public IConfigInvoker getConfigInvoker() {
    return m_configInvoker;
  }

  @Override
  public ITestInvoker getTestInvoker() {
    return m_testInvoker;
  }
}
