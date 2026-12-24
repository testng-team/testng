package org.testng.internal.reflect;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.internal.parameters.ParameterInjector;

/**
 * Thrown when the arguments do not fit the parameters of a method. A {@link MethodMatcher} throws
 * it, and so does {@link ParameterInjector} when it finds arguments left over in strict mode.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public class MethodMatcherException extends TestNGException {

  /**
   * Creates the exception with a message that names the method, its parameters and the arguments.
   *
   * @param message the start of the message.
   * @param method the method.
   * @param args the arguments.
   */
  public MethodMatcherException(final String message, final Method method, final Object[] args) {
    this(generateMessage(message, method, args));
  }

  /**
   * Creates the exception with a message.
   *
   * @param message the message.
   */
  public MethodMatcherException(@Nullable String message) {
    super(message);
  }

  /**
   * Creates the exception with a message and a cause.
   *
   * @param message the message.
   * @param cause the cause.
   */
  public MethodMatcherException(String message, Throwable cause) {
    super(message, cause);
  }

  /**
   * Creates the exception with a cause.
   *
   * @param cause the cause.
   */
  public MethodMatcherException(Throwable cause) {
    super(cause);
  }

  /**
   * Builds a message that names the constructor, its parameters and the arguments.
   *
   * @param message the start of the message.
   * @param constructor the constructor.
   * @param args the arguments.
   * @return the message.
   */
  public static String generateConstructorMessage(
      final String message, final Constructor constructor, final Object[] args) {
    // Both parameter getters return an empty array for null. So only the name can be null.
    return generateMessage(
        message,
        constructor != null ? constructor.getName() : null,
        "Constructor",
        ReflectionRecipes.getConstructorParameters(constructor),
        args);
  }

  /**
   * Builds a message that names the method, its parameters and the arguments.
   *
   * @param message the start of the message.
   * @param method the method, or {@code null}.
   * @param args the arguments.
   * @return the message.
   */
  public static String generateMessage(
      final String message, final @Nullable Method method, final Object[] args) {
    return generateMessage(
        message,
        method != null ? method.getName() : null,
        "Method",
        ReflectionRecipes.getMethodParameters(method),
        args);
  }

  private static String generateMessage(
      final String message,
      final @Nullable String name,
      final String prefix,
      Parameter[] parameter,
      final Object[] args) {
    final StringBuilder sb = new StringBuilder();
    sb.append(message).append("\n").append(prefix).append(": ");
    if (name != null) {
      sb.append(name).append("(").append(Arrays.toString(parameter)).append(")");
    } else {
      sb.append("null");
    }
    sb.append("\n").append("Arguments: ");
    if (args != null) {
      sb.append("[");
      for (int i = 0; i < args.length; i++) {
        final Object arg = args[i];
        if (arg != null) {
          sb.append("(").append(arg.getClass().getName()).append(") ").append(stringify(arg));
        } else {
          sb.append("null");
        }
        if (i < args.length - 1) {
          sb.append(",");
        }
      }
      sb.append("]");
    } else {
      sb.append("Arguments: null");
    }
    return sb.toString();
  }

  private static String stringify(Object object) {
    if (!object.getClass().isArray()) {
      return object.toString();
    }
    final int length = Array.getLength(object);
    final Object[] elements = new Object[length];
    for (int i = 0; i < length; i++) {
      elements[i] = Array.get(object, i);
    }
    return Arrays.toString(elements);
  }
}
