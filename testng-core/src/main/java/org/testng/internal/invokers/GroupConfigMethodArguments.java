package org.testng.internal.invokers;

import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.xml.XmlSuite;

/**
 * The arguments of one call that runs the before-groups or after-groups methods for a test method.
 * Build them with {@link Builder}.
 */
public class GroupConfigMethodArguments extends Arguments {

  private final ConfigurationGroupMethods groupMethods;

  private GroupConfigMethodArguments(
      ITestNGMethod testMethod,
      ConfigurationGroupMethods groupMethods,
      Map<String, String> params,
      Object instance) {
    super(instance, testMethod, params);
    this.groupMethods = groupMethods;
  }

  /**
   * Returns the group configuration methods of the {@code <test>}.
   *
   * @return the group methods.
   */
  public ConfigurationGroupMethods getGroupMethods() {
    return groupMethods;
  }

  /**
   * A group configuration is always tied to the test method that triggered it, so this narrows the
   * inherited contract back. See {@link TestMethodArguments#getTestMethod()} for why the base is
   * nullable at all.
   */
  @Override
  public ITestNGMethod getTestMethod() {
    return Objects.requireNonNull(super.getTestMethod());
  }

  /** Always present, for the same reason as {@link #getTestMethod()}. */
  @Override
  public Object getInstance() {
    return Objects.requireNonNull(super.getInstance());
  }

  /**
   * Returns the suite of the {@code <test>} of the test method.
   *
   * @return the suite.
   * @throws NullPointerException when the test method has no {@code <test>}.
   */
  public XmlSuite getSuite() {
    return Objects.requireNonNull(
            getTestMethod().getXmlTest(), "a grouped configuration method belongs to a <test>")
        .getSuite();
  }

  /**
   * Builds a {@link GroupConfigMethodArguments}. The test method, the group methods, the parameters
   * and the instance are required.
   */
  public static class Builder {

    private @Nullable ITestNGMethod testMethod;
    private @Nullable ConfigurationGroupMethods groupMethods;
    private @Nullable Map<String, String> params;
    private @Nullable Object instance;

    /**
     * Sets the test method that the group methods run for.
     *
     * @return this builder.
     */
    public Builder forTestMethod(ITestNGMethod testMethod) {
      this.testMethod = testMethod;
      return this;
    }

    /**
     * Sets the group configuration methods of the {@code <test>}.
     *
     * @return this builder.
     */
    public Builder withGroupConfigMethods(ConfigurationGroupMethods groupMethods) {
      this.groupMethods = groupMethods;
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
     * Sets the test instance. {@link #build()} rejects {@code null}.
     *
     * @return this builder.
     */
    public Builder forInstance(@Nullable Object instance) {
      this.instance = instance;
      return this;
    }

    /**
     * Builds the arguments.
     *
     * @return the arguments.
     * @throws NullPointerException when a value is not set.
     */
    public GroupConfigMethodArguments build() {
      return new GroupConfigMethodArguments(
          Objects.requireNonNull(testMethod),
          Objects.requireNonNull(groupMethods),
          Objects.requireNonNull(params),
          Objects.requireNonNull(instance));
    }
  }
}
