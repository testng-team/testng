package org.testng.internal.reflect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Loads classes by name, or by the path of their file. */
public final class ClassLoadingHelper {

  /**
   * The index of the first segment of the last path that belonged to the class name. For {@code
   * c:/java/classes/com/foo/A.class}, the segments are {@code c:}, {@code java}, {@code classes},
   * {@code com}, {@code foo} and {@code A}, so the index is 3. The next path often has the same
   * root, so this index is tried first.
   */
  // TODO every caller shares this index, and a shorter path fails. See
  // https://github.com/testng-team/testng/issues/4021
  private static int lastGoodRootIndex = -1;

  private ClassLoadingHelper() {}

  /**
   * Puts the context class loader of the current thread before other class loaders.
   *
   * @param loaders the other class loaders.
   * @return a new list. When the thread has no context class loader, it holds only the others.
   */
  public static List<ClassLoader> withContextClassLoader(List<ClassLoader> loaders) {
    List<ClassLoader> all = new ArrayList<>();
    ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
    if (contextClassLoader != null) {
      all.add(contextClassLoader);
    }
    all.addAll(loaders);
    return all;
  }

  /**
   * Loads a class with the first class loader that finds it.
   *
   * @param className the name of the class.
   * @param loaders the class loaders, in the order to try. A {@code null} one is skipped.
   * @param onNotFound receives the error of each class loader that does not find the class.
   * @return the class, or {@code null} when no class loader finds it.
   */
  public static @Nullable Class<?> loadClass(
      String className, List<ClassLoader> loaders, Consumer<Throwable> onNotFound) {
    for (ClassLoader loader : loaders) {
      if (loader == null) {
        continue;
      }
      try {
        return loader.loadClass(className);
      } catch (ClassNotFoundException | NoClassDefFoundError e) {
        onNotFound.accept(e);
      }
    }
    return null;
  }

  /**
   * Finds the class of a source file or a class file. The path does not tell where the package
   * starts. So this method tries the name of the file, then adds the directories one by one, from
   * the last one: {@code A}, {@code foo.A}, {@code com.foo.A}.
   *
   * @param file a path that ends in {@code .class} or {@code .java}. The separators can be {@code
   *     /} or {@code \\}.
   * @param loader loads a class by name, and returns {@code null} when there is no such class.
   * @return the class, or {@code null} when no name fits.
   */
  public static @Nullable Class<?> loadClassOfFile(
      String file, Function<String, @Nullable Class<?>> loader) {
    int extensionIndex = file.lastIndexOf(".class");
    if (extensionIndex == -1) {
      extensionIndex = file.lastIndexOf(".java");
    }
    String[] segments = file.substring(0, extensionIndex).split("[/\\\\]", -1);

    if (lastGoodRootIndex != -1) {
      StringBuilder className = new StringBuilder(segments[lastGoodRootIndex]);
      for (int i = lastGoodRootIndex + 1; i < segments.length; i++) {
        className.append(".").append(segments[i]);
      }
      Class<?> result = loader.apply(className.toString());
      if (result != null) {
        return result;
      }
    }

    String className = "";
    for (int i = segments.length - 1; i >= 0; i--) {
      className = className.isEmpty() ? segments[i] : segments[i] + "." + className;
      Class<?> result = loader.apply(className);
      if (result != null) {
        lastGoodRootIndex = i;
        return result;
      }
    }
    return null;
  }
}
