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
 * <p>Declare your variables with this type, and not with {@code
 * org.testng.internal.ConstructorOrMethod}:
 *
 * <pre>{@code
 * public class TestNames implements IInvokedMethodListener {
 *
 *   @Override
 *   public void beforeInvocation(IInvokedMethod invoked, ITestResult result) {
 *     IConstructorOrMethod member = invoked.getTestMethod().getConstructorOrMethod();
 *     Test test = member.getExecutable().getAnnotation(Test.class);
 *     System.out.println(member.getName() + ": " + (test == null ? "" : test.description()));
 *   }
 * }
 * }</pre>
 *
 * <p>This source code compiles with TestNG 8 and with TestNG 9. The compiled class does not work
 * with both: compile it again for TestNG 9, because the JVM finds a method by its return type.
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
  Class<?> getDeclaringClass();

  /**
   * Returns the name of the member.
   *
   * @return the name of the method, or the full name of the class for a constructor
   */
  String getName();

  /**
   * Returns the types of the parameters, in the order of the declaration.
   *
   * @return the types, or an empty array when there is no parameter
   */
  Class<?>[] getParameterTypes();

  /**
   * Returns the member when it is a method.
   *
   * @return the method, or {@code null} when the member is a constructor
   */
  @Nullable
  Method getMethod();

  /**
   * Returns the member when it is a constructor.
   *
   * @return the constructor, or {@code null} when the member is a method
   */
  @Nullable
  Constructor<?> getConstructor();
}
