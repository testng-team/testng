package org.testng.internal.invokers;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.xml.XmlSuite;

/**
 * The arguments of one call of {@link IConfigInvoker#invokeConfigurations}. TestNG builds them for
 * the suite, test, class, method and group configuration methods. Build them with {@link Builder}.
 */
public class ConfigMethodArguments extends MethodArguments {

  private @Nullable IClass testClass;
  private final ITestNGMethod[] allMethods;
  private final XmlSuite suite;
  private final @Nullable ITestResult testMethodResult;
  private final long ignoredFailureMark;
  private final int parametersIndex;
  private final int invocationCount;

  private ConfigMethodArguments(
      @Nullable IClass testClass,
      @Nullable ITestNGMethod currentTestMethod,
      ITestNGMethod[] allMethods,
      XmlSuite suite,
      Map<String, String> params,
      Object @Nullable [] parameterValues,
      @Nullable Object instance,
      @Nullable ITestResult testMethodResult,
      long ignoredFailureMark,
      int parametersIndex,
      int invocationCount) {
    super(instance, currentTestMethod, params, parameterValues);
    this.testClass = testClass;
    this.allMethods = allMethods;
    this.suite = suite;
    this.testMethodResult = testMethodResult;
    this.ignoredFailureMark = ignoredFailureMark;
    this.parametersIndex = parametersIndex;
    this.invocationCount = invocationCount;
  }

  /**
   * Returns the class whose configuration methods run. When it is set, the call runs only the
   * methods of this class.
   *
   * @return the class, or {@code null}. With {@code null}, the call runs the methods of each class,
   *     and sets this value to the class of the first method.
   */
  public @Nullable IClass getTestClass() {
    return testClass;
  }

  /**
   * Returns the configuration methods to run.
   *
   * @return the methods. The call keeps only those of {@link #getTestClass()} when that is set.
   */
  public ITestNGMethod[] getConfigMethods() {
    return allMethods;
  }

  /**
   * Returns the suite of the configuration methods.
   *
   * @return the suite.
   */
  public XmlSuite getSuite() {
    return suite;
  }

  /**
   * Returns the result of the test method that the before-method and after-method methods run
   * around. A configuration method can declare an {@link ITestResult} parameter to get it.
   *
   * @return the result, or {@code null} when the call does not set it. It is not set in the calls
   *     for the suite, test, class and group methods. It is not set in the {@code firstTimeOnly}
   *     and {@code lastTimeOnly} calls of a method with a thread pool either.
   */
  public @Nullable ITestResult getTestMethodResult() {
    return testMethodResult;
  }

  /**
   * Returns the mark that leaves out some recorded configuration failures for these methods. A
   * recorded failure does not count when the current thread recorded it up to the mark. A failure
   * that another thread recorded counts. A failure of a suite method counts.
   *
   * <p>Before each retry of a failed test method, TestNG takes {@link
   * IConfigInvoker#currentFailureMark()}. So a failure that the failed attempt recorded does not
   * stop the setup, the test method or the teardown of the retry. A failure during the retry still
   * counts.
   *
   * @return the mark to pass to {@link IConfigInvoker#hasConfigurationFailureFor}, or {@link
   *     IConfigInvoker#NO_IGNORED_FAILURES} when the invocation is not a retry.
   */
  public long getIgnoredFailureMark() {
    return ignoredFailureMark;
  }

  /**
   * Returns the index of the data provider row of this invocation. With the invocation count, it
   * tells one invocation from another when TestNG records and looks up a failure.
   *
   * @return the index. It is 0 when the method has no data provider, or when the call does not set
   *     it. It is not set in the calls for the suite, test, class and group methods. It is not set
   *     in the {@code firstTimeOnly} and {@code lastTimeOnly} calls of a method with a thread pool
   *     either.
   */
  public int getParametersIndex() {
    return parametersIndex;
  }

  /**
   * Returns the invocation count of the test method that TestNG uses to record and look up the
   * failures of these methods. When {@code TestInvoker} runs one invocation, the before-method
   * methods get the count at the start of the invocation. The after-method methods get that count
   * plus one. TestNG reads the count once and passes it here, because parallel workers share the
   * counter of the method. A second read can give another count.
   *
   * @return the count, or 0 when the call does not set it. It is not set in the calls for the
   *     suite, test, class and group methods. It is not set in the {@code firstTimeOnly} and {@code
   *     lastTimeOnly} calls of a method with a thread pool either.
   */
  public int getInvocationCount() {
    return invocationCount;
  }

  /**
   * Sets the class whose configuration methods run. {@link IConfigInvoker#invokeConfigurations}
   * calls it when the class is not set.
   *
   * @param testClass the class.
   */
  public void setTestClass(IClass testClass) {
    this.testClass = testClass;
  }

  /**
   * Builds a {@link ConfigMethodArguments}. The configuration methods, the suite and the parameters
   * are required.
   */
  public static class Builder {

    private @Nullable IClass testClass;
    private @Nullable ITestNGMethod currentTestMethod;
    private ITestNGMethod @Nullable [] allMethods;
    private @Nullable XmlSuite suite;
    private @Nullable Map<String, String> params;
    private Object @Nullable [] parameterValues;
    private @Nullable Object instance;
    private @Nullable ITestResult testMethodResult;
    private long ignoredFailureMark = IConfigInvoker.NO_IGNORED_FAILURES;
    private int parametersIndex;
    private int invocationCount;

    /**
     * Sets the class whose configuration methods run.
     *
     * @return this builder.
     */
    public Builder forTestClass(IClass testClass) {
      this.testClass = testClass;
      return this;
    }

    /**
     * Sets the test method that the configuration methods run for.
     *
     * @return this builder.
     */
    public Builder forTestMethod(ITestNGMethod currentTestMethod) {
      this.currentTestMethod = currentTestMethod;
      return this;
    }

    /**
     * Sets the configuration methods to run. A {@code null} array means no method.
     *
     * @return this builder.
     */
    public Builder usingConfigMethodsAs(ITestNGMethod[] allMethods) {
      if (allMethods == null) {
        allMethods = new ITestNGMethod[] {};
      }
      this.allMethods = allMethods;
      return this;
    }

    /**
     * Sets the configuration methods to run.
     *
     * @return this builder.
     */
    public Builder usingConfigMethodsAs(Collection<ITestNGMethod> allMethods) {
      return usingConfigMethodsAs(allMethods.toArray(new ITestNGMethod[0]));
    }

    /**
     * Sets the suite of the configuration methods.
     *
     * @return this builder.
     */
    public Builder forSuite(XmlSuite suite) {
      this.suite = suite;
      return this;
    }

    /**
     * Sets the testng.xml parameters of the call.
     *
     * @return this builder.
     */
    public Builder usingParameters(Map<String, String> params) {
      this.params = params;
      return this;
    }

    /**
     * Sets the parameter values of the test method.
     *
     * @return this builder.
     */
    public Builder usingParameterValues(Object @Nullable [] parameterValues) {
      this.parameterValues = parameterValues;
      return this;
    }

    /**
     * Sets the test instance.
     *
     * @return this builder.
     */
    public Builder usingInstance(@Nullable Object instance) {
      this.instance = instance;
      return this;
    }

    /**
     * Sets the result of the test method.
     *
     * @return this builder.
     */
    public Builder withResult(ITestResult testMethodResult) {
      this.testMethodResult = testMethodResult;
      return this;
    }

    /**
     * Sets the mark that leaves out some recorded configuration failures.
     *
     * @return this builder.
     */
    public Builder ignoringFailuresUpTo(long ignoredFailureMark) {
      this.ignoredFailureMark = ignoredFailureMark;
      return this;
    }

    /**
     * Sets the index of the data provider row.
     *
     * @return this builder.
     */
    public Builder withParametersIndex(int parametersIndex) {
      this.parametersIndex = parametersIndex;
      return this;
    }

    /**
     * Sets the invocation count that TestNG records and looks up failures with.
     *
     * @return this builder.
     */
    public Builder withInvocationCount(int invocationCount) {
      this.invocationCount = invocationCount;
      return this;
    }

    /**
     * Builds the arguments.
     *
     * @return the arguments.
     * @throws NullPointerException when the configuration methods, the suite or the parameters are
     *     not set.
     */
    public ConfigMethodArguments build() {
      return new ConfigMethodArguments(
          testClass,
          currentTestMethod,
          Objects.requireNonNull(allMethods),
          Objects.requireNonNull(suite),
          Objects.requireNonNull(params),
          parameterValues,
          instance,
          testMethodResult,
          ignoredFailureMark,
          parametersIndex,
          invocationCount);
    }
  }
}
