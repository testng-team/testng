package org.testng.internal.reflect;

import static org.testng.internal.reflect.InjectableParameter.Assistant.ALL_INJECTS;
import static org.testng.internal.reflect.InjectableParameter.Assistant.NONE;

import java.lang.reflect.Parameter;
import org.jspecify.annotations.Nullable;
import org.testng.internal.parameters.ParameterInjector;

/**
 * Checks whether a data provider row fits a test method. It tries {@link DirectMethodMatcher}
 * first, then {@link ArrayEndingMethodMatcher}. When neither fits, {@link
 * #getConformingArguments()} throws a {@link MethodMatcherException}.
 */
public class DataProviderMethodMatcher extends AbstractMethodMatcher {

  private final DirectMethodMatcher directMethodMatcher;
  private final ArrayEndingMethodMatcher arrayEndingMethodMatcher;
  private @Nullable MethodMatcher matchingMatcher = null;

  /**
   * Creates a matcher for the method and the row in the context.
   *
   * @param context the method, the row, and the other values that the matcher checks.
   */
  public DataProviderMethodMatcher(final MethodMatcherContext context) {
    super(context);
    this.directMethodMatcher = new DirectMethodMatcher(context);
    this.arrayEndingMethodMatcher = new ArrayEndingMethodMatcher(context);
  }

  /** {@inheritDoc} */
  @Override
  protected boolean hasConformance() {
    boolean matching = false;
    if (directMethodMatcher.conforms()) {
      matching = true;
      matchingMatcher = directMethodMatcher;
    } else if (arrayEndingMethodMatcher.conforms()) {
      matching = true;
      matchingMatcher = arrayEndingMethodMatcher;
    }
    return matching;
  }

  /** {@inheritDoc} */
  @Override
  public Object[] getConformingArguments() {
    if (getConforms() == null) {
      conforms();
    }
    if (matchingMatcher != null) {
      return matchingMatcher.getConformingArguments();
    }
    throw new MethodMatcherException(
        mismatchMessage(getContext()), getContext().getMethod(), getContext().getArguments());
  }

  private static String mismatchMessage(final MethodMatcherContext context) {
    final Parameter[] methodParameters = context.getMethodParameter();
    final Object[] arguments = context.getArguments();
    final int supplied = arguments == null ? 0 : arguments.length;
    if (methodParameters.length == 0) {
      return ("[%s] has no parameters defined but was found to be using a "
              + "data provider (either explicitly specified or "
              + "inherited from class level annotation).\nData provider mismatch")
          .formatted(context.getMethod());
    }
    // The data provider gives no value for a parameter that a resolver owns, as for an injected
    // one. Leave those parameters out of the count, or the count is wrong for those methods.
    final ResolvedParameters resolved = context.getResolvedParameters();
    final Parameter[] fromProvider =
        ParameterInjector.filter(methodParameters, ALL_INJECTS, resolved);
    final int expected = fromProvider.length;
    // A data provider can also give a value for each injectable parameter, because
    // DirectMethodMatcher also tries with them kept in. Without a resolver, that is all parameters.
    // ParameterInjector.inject decides what happens to those values. See GITHUB-2189.
    final int expectedWithNatives =
        ParameterInjector.filter(methodParameters, NONE, resolved).length;
    // The array takes the trailing values only when it is the last parameter that the caller
    // gives, in the declared order. ArrayEndingMethodMatcher uses the same rule.
    final Parameter[] declaredFromCaller = ParameterInjector.filter(methodParameters, ALL_INJECTS);
    final boolean arrayEnding =
        expected > 0
            && fromProvider[expected - 1].getType().isArray()
            && declaredFromCaller.length > 0
            && declaredFromCaller[declaredFromCaller.length - 1].equals(fromProvider[expected - 1]);
    if (arrayEnding) {
      if (supplied < expected) {
        return countMismatch(expected, supplied);
      }
      return typeMismatch();
    }
    if (supplied != expected && supplied != expectedWithNatives) {
      return countMismatch(expected, supplied);
    }
    return typeMismatch();
  }

  private static String countMismatch(final int expected, final int supplied) {
    return "Data provider mismatch: expected %d argument%s, got %d"
        .formatted(expected, expected == 1 ? "" : "s", supplied);
  }

  private static String typeMismatch() {
    return "Data provider mismatch: argument types do not match the method parameters";
  }
}
