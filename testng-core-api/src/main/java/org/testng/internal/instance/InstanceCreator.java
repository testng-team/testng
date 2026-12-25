package org.testng.internal.instance;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.internal.ClassLookup;

/** Utility class for object instantiations. */
public final class InstanceCreator {

  private static final String CANNOT_INSTANTIATE_CLASS = "Cannot instantiate class ";

  private InstanceCreator() {
    // Hide Constructor
  }

  // Named by String rather than by Class<T>, so T appears only in the return type and the cast
  // below is unchecked -- which is the check's complaint. It implements the ITestObjectFactory
  // overload of the same shape, so the signature is not ours to change.
  @SuppressWarnings("TypeParameterUnusedInFormals")
  public static <T> T newInstance(String className, Object... parameters) {
    Class<?> clazz = ClassLookup.forName(className);
    Objects.requireNonNull(clazz, "Could not find a valid class");
    return (T) newInstance(clazz, parameters);
  }

  /**
   * Creates an object with the public constructor that has no parameter.
   *
   * <p>This uses a method handle and not core reflection. Core reflection loads the parameter types
   * of every constructor of the class, so it fails when another constructor needs a class that is
   * not there (GITHUB-2578).
   *
   * <p>A method handle works only when the {@code org.testng} module reads the module of the class.
   * TestNG cannot name the modules of its users in its descriptor, so this method adds the read. It
   * gives TestNG no more access: the package must still be exported or open to {@code org.testng}.
   */
  public static <T> T newInstance(Class<T> clazz) {
    try {
      InstanceCreator.class.getModule().addReads(clazz.getModule());
      MethodHandle constructor =
          MethodHandles.lookup().findConstructor(clazz, MethodType.methodType(void.class));
      return (T) constructor.invoke();
    } catch (IllegalAccessException | NoSuchMethodException | SecurityException e) {
      throw new TestNGException(CANNOT_INSTANTIATE_CLASS + clazz.getName(), e);
    } catch (Throwable e) {
      throw new TestNGException(CANNOT_INSTANTIATE_CLASS + clazz.getName(), e);
    }
  }

  public static <T> T newInstance(Constructor<T> constructor, @Nullable Object... parameters) {
    try {
      return constructor.newInstance(parameters);
    } catch (InstantiationException | IllegalAccessException | InvocationTargetException e) {
      throw new TestNGException(
          CANNOT_INSTANTIATE_CLASS + constructor.getDeclaringClass().getName(), e);
    }
  }

  public static <T> T newInstance(Class<T> cls, Object... parameters) {
    if (parameters.length == 0) {
      return newInstance(cls);
    }
    Constructor<T> ctor = null;
    for (Constructor<?> c : cls.getConstructors()) {
      // Just comparing parameter array sizes. Comparing the parameter types
      // is more error prone since we need to take conversions into account
      // (int -> Integer, etc...).
      if (c.getParameterTypes().length == parameters.length) {
        ctor = (Constructor<T>) c;
        break;
      }
    }
    if (ctor == null) {
      throw new TestNGException("Couldn't find a constructor in " + cls);
    }
    return newInstance(ctor, parameters);
  }
}
