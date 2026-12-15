package org.testng.internal.invokers;

import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.internal.ConfigurationGroupMethods;

/**
 * The arguments to call a test method with: the instance, the method, the parameter values, and the
 * configuration methods that run around the call. Build them with {@link Builder}.
 *
 * <p>The parameter values can be {@code null}. {@code TestInvoker} first builds one with no
 * parameter values, as a template for the rows.
 */
public class TestMethodArguments extends MethodArguments {

  private final ITestClass testClass;
  private final int parametersIndex;
  private final ITestNGMethod[] beforeMethods;
  private final ITestNGMethod[] afterMethods;
  private final ConfigurationGroupMethods groupMethods;

  private TestMethodArguments(
      @Nullable Object instance,
      @Nullable ITestNGMethod tm,
      Object @Nullable [] parameterValues,
      int parametersIndex,
      Map<String, String> params,
      ITestClass testClass,
      ITestNGMethod[] beforeMethods,
      ITestNGMethod[] afterMethods,
      ConfigurationGroupMethods groupMethods) {
    super(instance, tm, params, parameterValues);
    this.parametersIndex = parametersIndex;
    this.beforeMethods = beforeMethods;
    this.afterMethods = afterMethods;
    this.groupMethods = groupMethods;
    this.testClass = testClass;
  }

  /**
   * Returns the index of the data provider row of this call.
   *
   * @return the index, or 0 when the builder did not set it.
   */
  public int getParametersIndex() {
    return parametersIndex;
  }

  /**
   * Returns the before-method configuration methods of the instance. {@code TestInvoker} filters
   * them again for each call, by {@code firstTimeOnly} and by group.
   *
   * @return the methods.
   */
  public ITestNGMethod[] getBeforeMethods() {
    return beforeMethods;
  }

  /**
   * Returns the after-method configuration methods of the instance. {@code TestInvoker} filters
   * them again for each call, by {@code lastTimeOnly} and by group.
   *
   * @return the methods.
   */
  public ITestNGMethod[] getAfterMethods() {
    return afterMethods;
  }

  /**
   * Returns the before-groups and after-groups configuration methods.
   *
   * @return the group methods.
   */
  public ConfigurationGroupMethods getGroupMethods() {
    return groupMethods;
  }

  /**
   * Returns the class of the test method.
   *
   * @return the test class.
   */
  public ITestClass getTestClass() {
    return testClass;
  }

  /**
   * Returns the test method. The inherited method can return {@code null} only for {@link
   * ConfigMethodArguments}, because some configuration methods, such as the suite, test and class
   * ones, have no test method. A call of a test method has one. So this method does not return
   * {@code null}. It throws a NullPointerException when the builder did not set the method.
   */
  @Override
  public ITestNGMethod getTestMethod() {
    return Objects.requireNonNull(super.getTestMethod());
  }

  /**
   * Returns the test instance. Like {@link #getTestMethod()}, it does not return {@code null}. It
   * throws a NullPointerException when the instance is {@code null}.
   */
  @Override
  public Object getInstance() {
    return Objects.requireNonNull(super.getInstance());
  }

  /**
   * Builds a {@link TestMethodArguments}. The parameters, the test class, the before and after
   * methods and the group methods are required.
   */
  public static class Builder {

    private @Nullable Object instance;
    private @Nullable ITestNGMethod tm;
    private Object @Nullable [] parameterValues;
    private int parametersIndex;
    private @Nullable Map<String, String> params;
    private @Nullable ITestClass testClass;
    private ITestNGMethod @Nullable [] beforeMethods;
    private ITestNGMethod @Nullable [] afterMethods;
    private @Nullable ConfigurationGroupMethods groupMethods;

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
     * Sets the test method.
     *
     * @return this builder.
     */
    public Builder forTestMethod(ITestNGMethod tm) {
      this.tm = tm;
      return this;
    }

    /**
     * Sets the parameter values of the call.
     *
     * @return this builder.
     */
    public Builder withParameterValues(Object @Nullable [] parameterValues) {
      this.parameterValues = parameterValues;
      return this;
    }

    /**
     * Sets the index of the data provider row of the call.
     *
     * @return this builder.
     */
    public Builder withParametersIndex(int parametersIndex) {
      this.parametersIndex = parametersIndex;
      return this;
    }

    /**
     * Sets the testng.xml parameters of the call.
     *
     * @return this builder.
     */
    public Builder withParameters(Map<String, String> params) {
      this.params = params;
      return this;
    }

    /**
     * Sets the class of the test method.
     *
     * @return this builder.
     */
    public Builder forTestClass(ITestClass testClass) {
      this.testClass = testClass;
      return this;
    }

    /**
     * Sets the before-method configuration methods.
     *
     * @return this builder.
     */
    public Builder usingBeforeMethods(ITestNGMethod[] beforeMethods) {
      this.beforeMethods = beforeMethods;
      return this;
    }

    /**
     * Sets the after-method configuration methods.
     *
     * @return this builder.
     */
    public Builder usingAfterMethods(ITestNGMethod[] afterMethods) {
      this.afterMethods = afterMethods;
      return this;
    }

    /**
     * Sets the before-groups and after-groups configuration methods.
     *
     * @return this builder.
     */
    public Builder usingGroupMethods(ConfigurationGroupMethods groupMethods) {
      this.groupMethods = groupMethods;
      return this;
    }

    /**
     * Copies each value of other arguments into this builder.
     *
     * @param attributes the arguments to copy.
     * @return this builder.
     */
    public Builder usingArguments(TestMethodArguments attributes) {
      return usingInstance(attributes.getInstance())
          .forTestMethod(attributes.getTestMethod())
          .withParameterValues(attributes.getParameterValues())
          .withParametersIndex(attributes.getParametersIndex())
          .withParameters(attributes.getParameters())
          .forTestClass(attributes.getTestClass())
          .usingBeforeMethods(attributes.getBeforeMethods())
          .usingAfterMethods(attributes.getAfterMethods())
          .usingGroupMethods(attributes.getGroupMethods());
    }

    /**
     * Builds the arguments.
     *
     * @return the arguments.
     * @throws NullPointerException when a required value is not set.
     */
    public TestMethodArguments build() {
      return new TestMethodArguments(
          instance,
          tm,
          parameterValues,
          parametersIndex,
          Objects.requireNonNull(params),
          Objects.requireNonNull(testClass),
          Objects.requireNonNull(beforeMethods),
          Objects.requireNonNull(afterMethods),
          Objects.requireNonNull(groupMethods));
    }
  }
}
