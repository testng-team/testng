package org.testng.internal.reflect;

import static org.testng.internal.reflect.InjectableParameter.Assistant.ALL_INJECTS;
import static org.testng.internal.reflect.InjectableParameter.Assistant.NONE;

import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.testng.internal.parameters.ParameterMatcher;

/**
 * Matches when the arguments fit the parameters one to one. It first leaves out all the parameters
 * that TestNG can inject. When that does not match, it keeps them. In both passes, it leaves out
 * the parameters that a resolver owns.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public class DirectMethodMatcher extends AbstractNodeMethodMatcher {

  /**
   * Creates a matcher for the method and the arguments in the context.
   *
   * @param context the method, the arguments, and the other values that the matcher checks.
   */
  public DirectMethodMatcher(final MethodMatcherContext context) {
    super(context);
  }

  /** {@inheritDoc} */
  @Override
  protected List<Set<InjectableParameter>> getConformanceInjectsOrder() {
    final List<Set<InjectableParameter>> injectsOrder = new ArrayList<>(1);
    injectsOrder.add(ALL_INJECTS);
    injectsOrder.add(NONE);
    return injectsOrder;
  }

  /** {@inheritDoc} */
  @Override
  protected boolean match(final Parameter[] parameters, final Object[] arguments) {
    return ParameterMatcher.exactMatch(parameters, getContext().getArguments());
  }

  /** {@inheritDoc} */
  @Override
  protected Object[] matchingArguments(Parameter[] parameters, Object[] arguments) {
    return arguments;
  }
}
