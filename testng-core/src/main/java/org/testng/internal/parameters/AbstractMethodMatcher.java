package org.testng.internal.parameters;

import org.jspecify.annotations.Nullable;

/**
 * The base class of the {@link MethodMatcher} implementations. It keeps the context, and it keeps
 * the result of the last {@link #conforms()} call.
 */
public abstract class AbstractMethodMatcher implements MethodMatcher {

  private final MethodMatcherContext context;
  private @Nullable Boolean conforms = null;

  /**
   * Creates a matcher for the method and the arguments in the context.
   *
   * @param context the method, the arguments, and the other values that the matcher checks.
   */
  public AbstractMethodMatcher(final MethodMatcherContext context) {
    this.context = context;
  }

  /**
   * Returns the context that this matcher checks.
   *
   * @return the context.
   */
  protected MethodMatcherContext getContext() {
    return context;
  }

  /**
   * Returns the result of the last {@link #conforms()} call. When {@link #hasConformance()} throws
   * an exception, {@code conforms()} keeps {@code false} and throws the exception again.
   *
   * @return the result, or {@code null} when {@code conforms()} has not been called.
   */
  protected @Nullable Boolean getConforms() {
    return conforms;
  }

  /** {@inheritDoc} */
  @Override
  public boolean conforms() {
    boolean hasConformance = false;
    try {
      hasConformance = hasConformance();
    } finally {
      conforms = hasConformance ? Boolean.TRUE : Boolean.FALSE;
    }
    return hasConformance;
  }

  /**
   * Checks whether the arguments fit the parameters of the method. {@link #conforms()} calls it.
   *
   * @return {@code true} when the arguments fit.
   */
  protected abstract boolean hasConformance();
}
