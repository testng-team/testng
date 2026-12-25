package org.testng.internal.parameters;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestResult;

/**
 * The values that a {@link MethodMatcher} checks: the method, its parameters, the arguments, the
 * values that TestNG can inject, and the parameters that a resolver owns.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public class MethodMatcherContext {
  private final Method method;
  private final Parameter[] methodParameter;
  private final Object[] arguments;
  private final ITestContext testContext;
  private final @Nullable ITestResult testResult;
  private final ResolvedParameters resolvedParameters;

  /**
   * Creates a context in which no resolver owns a parameter.
   *
   * @param method the method to call.
   * @param arguments the arguments to check, for example a data provider row.
   * @param testContext the context of the {@code <test>}.
   * @param testResult the result to inject into an {@link org.testng.ITestResult} parameter, or
   *     {@code null}.
   */
  public MethodMatcherContext(
      final Method method,
      final Object[] arguments,
      final ITestContext testContext,
      final @Nullable ITestResult testResult) {
    this(method, arguments, testContext, testResult, ResolvedParameters.none());
  }

  /**
   * Creates a context for a method in which an {@link org.testng.IParameterResolver} can own
   * parameters.
   *
   * @param method the method to call.
   * @param arguments the arguments to check, for example a data provider row.
   * @param testContext the context of the {@code <test>}.
   * @param testResult the result to inject into an {@link org.testng.ITestResult} parameter, or
   *     {@code null}.
   * @param resolvedParameters the parameters that a resolver gives a value for, in place of the
   *     arguments.
   */
  public MethodMatcherContext(
      final Method method,
      final Object[] arguments,
      final ITestContext testContext,
      final @Nullable ITestResult testResult,
      final ResolvedParameters resolvedParameters) {
    this.method = method;
    this.methodParameter = method == null ? new Parameter[0] : method.getParameters();
    this.arguments = arguments;
    this.testContext = testContext;
    this.testResult = testResult;
    this.resolvedParameters = resolvedParameters;
  }

  /**
   * Returns the parameters that a resolver owns.
   *
   * @return the parameters that a resolver owns.
   */
  public ResolvedParameters getResolvedParameters() {
    return resolvedParameters;
  }

  /**
   * Returns the parameters of the method.
   *
   * @return the parameters.
   */
  public Parameter[] getMethodParameter() {
    return methodParameter;
  }

  /**
   * Returns the method to call.
   *
   * @return the method.
   */
  public Method getMethod() {
    return method;
  }

  /**
   * Returns the arguments to check.
   *
   * @return the arguments.
   */
  public Object[] getArguments() {
    return arguments;
  }

  /**
   * Returns the context of the {@code <test>}.
   *
   * @return the context.
   */
  public ITestContext getTestContext() {
    return testContext;
  }

  /**
   * Returns the result to inject into an {@link ITestResult} parameter.
   *
   * @return the result, or {@code null}.
   */
  public @Nullable ITestResult getTestResult() {
    return testResult;
  }
}
