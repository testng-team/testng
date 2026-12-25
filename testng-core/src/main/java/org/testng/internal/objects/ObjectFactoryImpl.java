package org.testng.internal.objects;

import java.lang.reflect.Constructor;
import org.jspecify.annotations.Nullable;
import org.testng.ITestObjectFactory;
import org.testng.TestNGException;
import org.testng.internal.instance.InstanceCreator;

/**
 * An {@link ITestObjectFactory} that can try a second constructor when the first one fails. A suite
 * uses it when its configuration has no object factory.
 *
 * <p>This applies only to {@link #newInstance(Constructor, Object...)}, and only when {@code
 * InstanceCreator.newInstance} throws a {@link TestNGException}. That happens, for example, when
 * the given constructor throws an exception, or when the class is abstract. Then it calls the
 * public constructor of the class that takes a {@code String}. It passes {@code "Default test
 * name"}. When the class has no modifiers at all, it returns {@code null} instead. Another
 * exception gets no second try. For example, an {@code IllegalArgumentException} for an argument of
 * the wrong type becomes a {@link TestNGException}.
 *
 * @since 5.6
 */
public class ObjectFactoryImpl implements ITestObjectFactory {

  @Override
  public <T> @Nullable T newInstance(Constructor<T> constructor, Object... params) {
    if (constructor == null) {
      throw new IllegalArgumentException("Constructor cannot be null.");
    }
    try {
      constructor.setAccessible(true);
      return InstanceCreator.newInstance(constructor, params);
    } catch (TestNGException ex) {
      return tryOtherConstructor(constructor.getDeclaringClass());
    } catch (SecurityException e) {
      throw new TestNGException(constructor.getName() + " must be public", e);
    } catch (Exception ex) {
      throw new TestNGException(
          "Cannot instantiate class " + constructor.getDeclaringClass().getName(), ex);
    }
  }

  private static <T> @Nullable T tryOtherConstructor(Class<T> declaringClass) {
    T result;
    try {
      // A class with no modifiers gets no instance. For example, a class that is package-private,
      // not static, not final and not abstract.
      if (declaringClass.getModifiers() == 0) {
        return null;
      }

      Constructor<T> ctor = declaringClass.getConstructor(String.class);
      result = InstanceCreator.newInstance(ctor, "Default test name");
    } catch (Exception e) {
      String message = e.getMessage();
      if ((message == null) && (e.getCause() != null)) {
        message = e.getCause().getMessage();
      }
      String error =
          "Could not create an instance of class "
              + declaringClass
              + (message != null ? (": " + message) : "")
              + ".\nPlease make sure it has a constructor that accepts either a String or no parameter.";
      throw new TestNGException(error);
    }

    return result;
  }
}
