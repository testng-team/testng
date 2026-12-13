package org.testng.internal.invokers;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;

/** {@link Arguments} that also carry the parameter values of a test method. */
public class MethodArguments extends Arguments {

  /** The parameter values of the test method, or {@code null}. */
  protected final Object @Nullable [] parameterValues;

  /**
   * Creates the arguments.
   *
   * @param instance the test instance, or {@code null}.
   * @param tm the test method, or {@code null}.
   * @param params the testng.xml parameters of the call.
   * @param parameterValues the parameter values of the test method, or {@code null}.
   */
  protected MethodArguments(
      @Nullable Object instance,
      @Nullable ITestNGMethod tm,
      Map<String, String> params,
      Object @Nullable [] parameterValues) {
    super(instance, tm, params);
    this.parameterValues = parameterValues;
  }

  /**
   * Returns the parameter values of the test method.
   *
   * @return the values, or {@code null} when the caller gave none.
   */
  public Object @Nullable [] getParameterValues() {
    return parameterValues;
  }
}
