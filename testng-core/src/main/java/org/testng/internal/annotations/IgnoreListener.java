package org.testng.internal.annotations;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Ignore;
import org.testng.internal.Utils;

/**
 * An annotation transformer that applies {@code @Ignore}. It disables a {@code @Test} when one of
 * these has {@code @Ignore}:
 *
 * <ul>
 *   <li>The method.
 *   <li>The class that declares the method. When the annotation is on a class, that class.
 *   <li>The class in which TestNG found the annotation.
 *   <li>A superclass of one of these two classes.
 *   <li>The package of one of these two classes, or a parent package. The package of a superclass
 *       does not count. Each package is read in the context of the class loader of the class that
 *       owns it, and the search reads the {@code package-info} of every parent package, even when
 *       Java has loaded no class in it. See GITHUB-3726.
 * </ul>
 *
 * <p>Each search through a class and its superclasses stops at the nearest {@code @Ignore}. Each
 * search through a package and its parent packages stops at the first one. For each {@code @Ignore}
 * that a search finds and that has a value, the transformer adds the value to the front of the
 * description. If both searches find the same declaration, the transformer adds its value once. The
 * transformer does not change a {@code @Test} that is already disabled.
 */
public class IgnoreListener implements IAnnotationTransformer {

  @Override
  public void transform(
      ITestAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor testConstructor,
      @Nullable Method testMethod) {
    transform(annotation, testClass, testConstructor, testMethod, null);
  }

  @Override
  public void transform(
      ITestAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor tc,
      @Nullable Method testMethod,
      @Nullable Class<?> clazz) {
    if (!annotation.getEnabled()) {
      return;
    }
    Class<?> typedTestClass = testClass;
    if (testMethod != null) {
      ignoreTest(annotation, testMethod);
      typedTestClass = testMethod.getDeclaringClass();
    }
    Class<?> ignoredClass = findIgnoredClass(typedTestClass);
    Package ignoredPackage = findIgnoredPackage(typedTestClass);
    ignoreTest(annotation, ignoredClass);
    ignoreTest(annotation, ignoredPackage);
    if (clazz != null && clazz != typedTestClass) {
      Class<?> otherClass = findIgnoredClass(clazz);
      if (otherClass != ignoredClass) {
        ignoreTest(annotation, otherClass);
      }
      Package otherPackage = findIgnoredPackage(clazz);
      if (!Objects.equals(otherPackage, ignoredPackage)) {
        ignoreTest(annotation, otherPackage);
      }
    }
  }

  private static @Nullable Class<?> findIgnoredClass(@Nullable Class<?> clazz) {
    while (clazz != null && !clazz.isAnnotationPresent(Ignore.class)) {
      clazz = clazz.getSuperclass();
    }
    return clazz;
  }

  private static void ignoreTest(ITestAnnotation annotation, @Nullable AnnotatedElement source) {
    Ignore ignore = source == null ? null : source.getAnnotation(Ignore.class);
    if (ignore == null) {
      return;
    }
    annotation.setEnabled(false);
    updateDescription(annotation, ignore);
  }

  private static void updateDescription(ITestAnnotation annotation, Ignore ignore) {
    if (ignore.value().isEmpty()) {
      return;
    }
    String ignoredDescription;
    if (annotation.getDescription() == null || annotation.getDescription().isEmpty()) {
      ignoredDescription = ignore.value();
    } else {
      ignoredDescription = ignore.value() + ": " + annotation.getDescription();
    }
    annotation.setDescription(ignoredDescription);
  }

  /**
   * Searches the package of the given class and, when that package holds none, its parent packages
   * for an {@code @Ignore}. The package is the one that the JVM defined for the class loader of the
   * given class, so a test class that an isolated class loader defined reads its annotations in the
   * context of that loader. The package is never looked up again by name, which would resolve it in
   * the context of the loader of TestNG itself and could return a same-named package with other
   * annotations. See GITHUB-3726.
   */
  private static @Nullable Package findIgnoredPackage(@Nullable Class<?> clazz) {
    if (clazz == null) {
      return null;
    }
    Package testPackage = clazz.getPackage();
    if (testPackage == null || testPackage.isAnnotationPresent(Ignore.class)) {
      return testPackage;
    }
    return findIgnoredPackage(testPackage.getName(), clazz.getClassLoader());
  }

  /**
   * Searches the named package and, when that package holds none, its parent packages for an
   * {@code @Ignore}. A package in which Java has loaded no class has no {@code Package} object, so
   * its {@code package-info} is loaded on demand to read the annotation from it. A package with
   * neither a loaded class nor a {@code package-info} carries no annotation, and the search
   * continues to the packages above it. See GITHUB-3726.
   */
  private static @Nullable Package findIgnoredPackage(
      String packageName, @Nullable ClassLoader loader) {
    Package testPackage = findPackage(packageName, loader);
    if (testPackage != null && testPackage.isAnnotationPresent(Ignore.class)) {
      return testPackage;
    }
    String[] parts = Utils.splitOnLiteral(packageName, ".");
    String[] parentParts = Arrays.copyOf(parts, parts.length - 1);
    String parentPackageName = String.join(".", parentParts);
    if (parentPackageName.isEmpty()) {
      return null;
    }
    return findIgnoredPackage(parentPackageName, loader);
  }

  /**
   * Reads the {@code Package} of the named package in the context of the given class loader, which
   * is the class loader of the test class. A missing {@code package-info} means that the package
   * carries no annotation. A {@code package-info} that fails to link is not read as missing: the
   * {@code LinkageError} propagates to the caller.
   */
  private static @Nullable Package findPackage(String packageName, @Nullable ClassLoader loader) {
    try {
      Class<?> packageInfo = Class.forName(packageName + ".package-info", false, loader);
      return packageInfo.getPackage();
    } catch (ClassNotFoundException e) {
      // The package has no package-info, so it carries no annotations.
      return null;
    }
  }
}
