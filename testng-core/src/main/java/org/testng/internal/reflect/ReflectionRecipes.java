package org.testng.internal.reflect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;

/**
 * Helpers that read the parameters of a method or a constructor.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public final class ReflectionRecipes {

  private ReflectionRecipes() {
    throw new TestNGException("Service is not meant to have instances");
  }

  /**
   * Checks whether a value can be passed to a parameter of the given type. For a primitive type,
   * its boxed type fits, and so do the boxed types that widen to it.
   *
   * @param reference the parameter type.
   * @param object the value. {@code null} fits each type that is not primitive.
   * @return {@code true} when the value fits.
   */
  public static boolean isInstanceOf(final Class<?> reference, final @Nullable Object object) {
    return TypeAssignability.isInstanceOf(reference, object);
  }

  /**
   * Returns the types of the parameters.
   *
   * @param parameters the parameters.
   * @return the types, in the same order.
   */
  public static Class<?>[] classesFromParameters(final Parameter[] parameters) {
    final Class<?>[] classes = new Class<?>[parameters.length];
    int i = 0;
    for (final Parameter parameter : parameters) {
      classes[i] = parameter.getType();
      i++;
    }
    return classes;
  }

  /**
   * Returns the parameters of a method.
   *
   * @param method the method, or {@code null}.
   * @return the parameters, or an empty array when {@code method} is {@code null}.
   */
  public static Parameter[] getMethodParameters(final @Nullable Method method) {
    if (method == null) {
      return new Parameter[] {};
    }
    return method.getParameters();
  }

  /**
   * Returns the parameters of a constructor.
   *
   * @param constructor the constructor.
   * @return the parameters, or an empty array when {@code constructor} is {@code null}.
   */
  public static Parameter[] getConstructorParameters(final Constructor<?> constructor) {
    if (constructor == null) {
      return new Parameter[] {};
    }
    return constructor.getParameters();
  }
}
