package org.testng.internal.parameters;

import java.lang.reflect.Parameter;
import org.jspecify.annotations.Nullable;
import org.testng.internal.reflect.TypeAssignability;

/** Checks whether a list of arguments fits the parameters of a method. */
public final class ParameterMatcher {

  private ParameterMatcher() {}

  /**
   * Checks whether the arguments fit the parameters one to one.
   *
   * @param parameters the parameters.
   * @param args the arguments. The array must not be {@code null}. An argument in it can be {@code
   *     null}, which fits each type that is not primitive.
   * @return {@code true} when there are as many arguments as parameters, and each argument fits its
   *     parameter.
   */
  public static boolean exactMatch(Parameter[] parameters, @Nullable Object[] args) {
    return parameters.length == args.length && firstArgumentsFit(parameters, args, args.length);
  }

  /**
   * Checks whether the arguments fit the parameters when the last parameter is an array. The first
   * arguments must fit the first parameters, one to one. Each argument after them must fit the
   * element type of the array, and there must be at least one such argument.
   *
   * <p>For example, the parameters {@code (A, B, C[])} fit the arguments {@code {a, b, c1, c2}} as
   * {@code {a, b, {c1, c2}}}. A varargs parameter {@code C...} is the same as {@code C[]}.
   *
   * @param parameters the parameters.
   * @param args the arguments. The array must not be {@code null}. An argument in it can be {@code
   *     null}, which fits each type that is not primitive.
   * @return {@code true} when the arguments fit. {@code false} when the last parameter is not an
   *     array.
   */
  public static boolean matchArrayEnding(Parameter[] parameters, @Nullable Object[] args) {
    if (parameters.length == 0 || args.length < parameters.length) {
      return false;
    }
    int arrayIndex = parameters.length - 1;
    Class<?> arrayType = parameters[arrayIndex].getType();
    if (!arrayType.isArray() || !firstArgumentsFit(parameters, args, arrayIndex)) {
      return false;
    }
    Class<?> elementType = arrayType.getComponentType();
    for (int i = arrayIndex; i < args.length; i++) {
      if (!TypeAssignability.isInstanceOf(elementType, args[i])) {
        return false;
      }
    }
    return true;
  }

  /** Checks the first {@code count} arguments, each against the parameter at the same index. */
  private static boolean firstArgumentsFit(
      Parameter[] parameters, @Nullable Object[] args, int count) {
    for (int i = 0; i < count; i++) {
      if (!TypeAssignability.isInstanceOf(parameters[i].getType(), args[i])) {
        return false;
      }
    }
    return true;
  }
}
