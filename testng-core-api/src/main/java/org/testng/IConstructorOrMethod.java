package org.testng;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;

/**
 * The Java method or constructor that an {@link ITestNGMethod} describes.
 *
 * <p>It is a method for a test method and for a configuration method. It is a constructor for a
 * factory on a constructor.
 *
 * <p>This interface is not meant to be implemented by users.
 *
 * @since 8.0.0
 */
public interface IConstructorOrMethod {

  /**
   * Returns the member in the type that {@link Method} and {@link Constructor} share. It has the
   * name, the parameters and the annotations.
   *
   * @return the method or the constructor
   */
  Executable getExecutable();

  /**
   * Returns the class that declares the member.
   *
   * @return the declaring class
   */
  default Class<?> getDeclaringClass() {
    return getExecutable().getDeclaringClass();
  }

  /**
   * Returns the name of the member.
   *
   * @return the name of the method, or the full name of the class for a constructor
   */
  default String getName() {
    return getExecutable().getName();
  }

  /**
   * Returns the types of the parameters, in the order of the declaration.
   *
   * @return the types, or an empty array when there is no parameter
   */
  default Class<?>[] getParameterTypes() {
    return getExecutable().getParameterTypes();
  }

  /**
   * Returns the member when it is a method.
   *
   * @return the method, or {@code null} when the member is a constructor
   */
  default @Nullable Method getMethod() {
    Executable executable = getExecutable();
    return executable instanceof Method ? (Method) executable : null;
  }

  /**
   * Returns the member when it is a constructor.
   *
   * @return the constructor, or {@code null} when the member is a method
   */
  default @Nullable Constructor<?> getConstructor() {
    Executable executable = getExecutable();
    return executable instanceof Constructor ? (Constructor<?>) executable : null;
  }
}
