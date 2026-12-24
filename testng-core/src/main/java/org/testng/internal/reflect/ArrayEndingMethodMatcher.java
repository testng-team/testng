package org.testng.internal.reflect;

import static org.testng.internal.reflect.InjectableParameter.Assistant.ALL_INJECTS;

import java.lang.reflect.Array;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.testng.internal.parameters.ParameterInjector;
import org.testng.internal.parameters.ParameterMatcher;

/**
 * Matches when the last parameter is an array that takes the trailing arguments, and those
 * arguments fit its element type. To match, it leaves out all the parameters that TestNG can
 * inject, and the parameters that a resolver owns. {@code isTail} decides which parameter counts as
 * the last one. It leaves out only the parameters that TestNG can inject, so a parameter that a
 * resolver owns still counts there.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 * @see ParameterMatcher#matchArrayEnding(Parameter[], Object[])
 */
public class ArrayEndingMethodMatcher extends AbstractNodeMethodMatcher {

  /**
   * Creates a matcher for the method and the arguments in the context.
   *
   * @param context the method, the arguments, and the other values that the matcher checks.
   */
  public ArrayEndingMethodMatcher(final MethodMatcherContext context) {
    super(context);
  }

  /** {@inheritDoc} */
  @Override
  protected List<Set<InjectableParameter>> getConformanceInjectsOrder() {
    final List<Set<InjectableParameter>> injectsOrder = new ArrayList<>(1);
    injectsOrder.add(ALL_INJECTS);
    return injectsOrder;
  }

  /**
   * {@inheritDoc}
   *
   * @see ParameterMatcher#matchArrayEnding(Parameter[], Object[])
   */
  @Override
  protected boolean match(final Parameter[] parameters, final Object[] arguments) {
    return isTail(parameters)
        && ParameterMatcher.matchArrayEnding(parameters, getContext().getArguments());
  }

  /**
   * Tells whether the last of the given parameters is also the last parameter that the caller
   * gives, in the declared order. When a resolver owns a parameter after the array, the array is
   * last only after the filter. Then this matcher does not apply, and a row with more values than
   * parameters is a mismatch, as it is with no resolver.
   */
  private boolean isTail(final Parameter[] parameters) {
    if (parameters.length == 0) {
      return false;
    }
    final Parameter[] fromCaller =
        ParameterInjector.filter(getContext().getMethodParameter(), ALL_INJECTS);
    return fromCaller.length > 0
        && fromCaller[fromCaller.length - 1].equals(parameters[parameters.length - 1]);
  }

  /** {@inheritDoc} */
  @Override
  protected Object[] matchingArguments(final Parameter[] parameters, final Object[] arguments) {
    final Class<?>[] classes = ReflectionRecipes.classesFromParameters(parameters);
    final Object[] objects = new Object[classes.length];
    final Class<?> componentType = classes[classes.length - 1].getComponentType();
    final Object array = Array.newInstance(componentType, arguments.length - classes.length + 1);
    System.arraycopy(arguments, 0, objects, 0, classes.length - 1);
    int j = 0;
    for (int i = classes.length - 1; i < arguments.length; i++, j++) {
      Array.set(array, j, arguments[i]);
    }
    objects[classes.length - 1] = array;
    return objects;
  }
}
