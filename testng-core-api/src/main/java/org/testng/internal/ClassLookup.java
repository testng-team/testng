package org.testng.internal;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.internal.reflect.ClassLoadingHelper;

/** Finds the classes that a suite or an option names, with the class loaders TestNG knows. */
public final class ClassLookup {

  /** The additional class loaders to find classes in. */
  // CopyOnWriteArrayList rather than ArrayList: addClassLoader is public static and reachable
  // from a user thread, while forName iterates this list from the runner's. The Vector it
  // replaces gave a synchronised add and an iteration that was not safe at all.
  private static final List<ClassLoader> classLoaders = new CopyOnWriteArrayList<>();

  private ClassLookup() {}

  /**
   * Adds a class loader that {@link #forName(String)} tries after the context class loader.
   *
   * @param loader the class loader.
   */
  public static void addClassLoader(final ClassLoader loader) {
    classLoaders.add(loader);
  }

  /**
   * Tries to load the specified class using the context ClassLoader or if none, than from the
   * default ClassLoader. This method differs from the standard class loading methods in that it
   * does not throw an exception if the class is not found but returns null instead.
   *
   * @param className the class name to be loaded.
   * @return the class or null if the class is not found.
   */
  public static @Nullable Class<?> forName(final String className) {
    Class<?> result =
        ClassLoadingHelper.loadClass(
            className,
            ClassLoadingHelper.withContextClassLoader(classLoaders),
            ex -> {
              // With additional class loaders, it is legitimate to ignore ClassNotFoundException /
              // NoClassDefFoundError
              if (classLoaders.isEmpty()) {
                logClassNotFoundError(className, ex);
              }
            });
    if (result != null || RuntimeBehavior.shouldSkipUsingCallerClassLoader()) {
      return result;
    }

    try {
      return Class.forName(className);
    } catch (ClassNotFoundException cnfe) {
      logClassNotFoundError(className, cnfe);
      return null;
    }
  }

  private static void logClassNotFoundError(String className, Throwable ex) {
    Utils.log(
        ClassLookup.class.getSimpleName(),
        2,
        "Could not instantiate " + className + " : Class doesn't exist (" + ex.getMessage() + ")");
  }

  /**
   * Returns the Class object corresponding to the given name. The name may be of the following
   * form:
   *
   * <ul>
   *   <li>A class name: "org.testng.TestNG"
   *   <li>A class file name: "/testng/src/org/testng/TestNG.class"
   *   <li>A class source name: "d:\testng\src\org\testng\TestNG.java"
   * </ul>
   *
   * @param file the class name.
   * @return the class corresponding to the name specified.
   */
  public static Class<?> fileToClass(String file) {
    Class<?> result;
    if (file.endsWith(".class") || file.endsWith(".java")) {
      result = ClassLoadingHelper.loadClassOfFile(file, ClassLookup::forName);
    } else {
      // Doesn't end in .java or .class, assume it's a class name
      if (file.startsWith("class ")) {
        file = file.substring("class ".length());
      }
      result = forName(file);
    }
    if (result == null) {
      throw new TestNGException("Cannot load class from file: " + file);
    }
    return result;
  }
}
