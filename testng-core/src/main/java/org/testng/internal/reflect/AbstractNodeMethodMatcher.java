package org.testng.internal.reflect;

import java.lang.reflect.Parameter;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.internal.parameters.ParameterInjector;

/**
 * A matcher that tries sets of injectables in order. For each set, it leaves out the parameters
 * that {@link ParameterInjector#filter(java.lang.reflect.Parameter[], Set, ResolvedParameters)}
 * leaves out. Then it matches the other parameters against the arguments. The matcher uses the
 * first set that matches.
 */
public abstract class AbstractNodeMethodMatcher extends AbstractMethodMatcher {

  private Parameter @Nullable [] conformingParameters = null;

  /**
   * Creates a matcher for the method and the arguments in the context.
   *
   * @param context the method, the arguments, and the other values that the matcher checks.
   */
  public AbstractNodeMethodMatcher(final MethodMatcherContext context) {
    super(context);
  }

  /**
   * Returns the parameters that matched the arguments.
   *
   * @return the parameters, or {@code null} when no set of injectables has matched, or before the
   *     first check.
   */
  protected Parameter @Nullable [] getConformingParameters() {
    return conformingParameters;
  }

  /** {@inheritDoc} */
  @Override
  protected boolean hasConformance() {
    boolean matching = false;
    for (final Set<InjectableParameter> injects : getConformanceInjectsOrder()) {
      final Parameter[] parameters =
          ParameterInjector.filter(
              getContext().getMethodParameter(), injects, getContext().getResolvedParameters());
      matching = match(parameters, getContext().getArguments());
      if (matching) {
        conformingParameters = parameters;
        break;
      }
    }
    return matching;
  }

  /**
   * Returns the sets of injectables to try, in order.
   *
   * @return the sets.
   */
  protected abstract List<Set<InjectableParameter>> getConformanceInjectsOrder();

  /**
   * Checks whether the arguments fit the given parameters.
   *
   * @param parameters the parameters that are left after the filter.
   * @param arguments the arguments to check.
   * @return {@code true} when the arguments fit.
   */
  protected abstract boolean match(final Parameter[] parameters, final Object[] arguments);

  /** {@inheritDoc} */
  @Override
  public Object[] getConformingArguments() {
    if (getConforms() == null) {
      conforms();
    }
    // Read the value once. NullAway cannot carry a null check across two getter calls.
    final Parameter[] parameters = getConformingParameters();
    if (parameters == null) {
      throw new MethodMatcherException(
          this.getClass().getSimpleName() + " mismatch",
          getContext().getMethod(),
          getContext().getArguments());
    }

    return ParameterInjector.inject(
        getContext().getMethodParameter(),
        InjectableParameter.Assistant.ALL_INJECTS,
        getContext().getResolvedParameters(),
        matchingArguments(parameters, getContext().getArguments()),
        getContext().getMethod(),
        getContext().getTestContext(),
        getContext().getTestResult());
  }

  /**
   * Returns the arguments in the shape of the given parameters. {@link #getConformingArguments()}
   * then passes them to {@link ParameterInjector#inject} with all the injectables. So a parameter
   * that TestNG can inject gets the injected value, even when the arguments hold a value for it.
   * That argument then goes to the next parameter that takes a value from the arguments, if there
   * is one. {@link org.testng.annotations.NoInjection} stops the injection, so the parameter keeps
   * the value of the argument. A resolver can still own a parameter with {@link
   * org.testng.annotations.NoInjection}. Then the parameter gets the value of the resolver. See
   * GITHUB-2189.
   *
   * @param parameters the parameters that matched.
   * @param arguments the arguments.
   * @return one argument for each of the given parameters.
   */
  protected abstract Object[] matchingArguments(
      final Parameter[] parameters, final Object[] arguments);
}
