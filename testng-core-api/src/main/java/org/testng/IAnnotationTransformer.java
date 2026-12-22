package org.testng;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.IDataProviderAnnotation;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.IListenersAnnotation;
import org.testng.annotations.ITestAnnotation;

/**
 * A listener that can change the {@code @Test}, configuration, {@code @DataProvider},
 * {@code @Factory} and {@code @Listeners} annotations that TestNG reads from the test classes.
 * TestNG passes such an annotation to it when it reads the annotation, before it uses the
 * annotation. TestNG does not call a transformer whose {@link ITestNGListener#isEnabled()} returns
 * {@code false}.
 *
 * <p>TestNG uses one transformer. A second one that is enabled replaces the first, and TestNG logs
 * a warning. The transformer must reach TestNG before the run, for example through the {@code
 * <listeners>} tag of a suite file or the {@code -listener} option. TestNG does not use a
 * transformer that only a {@code @Listeners} annotation names.
 */
public interface IAnnotationTransformer extends ITestNGListener {

  /**
   * Changes a {@code @Test} annotation. Call the setters of {@code annotation} to change its
   * values. The default does nothing.
   *
   * <p>Only one of {@code testClass}, {@code testConstructor} and {@code testMethod} is not {@code
   * null}.
   *
   * @param annotation the annotation to change.
   * @param testClass the class, when TestNG reads the annotation for a class. Otherwise {@code
   *     null}.
   * @param testConstructor the constructor, when TestNG reads the annotation for a constructor.
   *     Otherwise {@code null}.
   * @param testMethod the method, when TestNG reads the annotation for a method. Otherwise {@code
   *     null}. When TestNG processes a method using a class-level {@code @Test} annotation, {@code
   *     testMethod} is still that method.
   */
  default void transform(
      ITestAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor testConstructor,
      @Nullable Method testMethod) {
    // not implemented
  }

  /**
   * Changes a configuration annotation, such as {@code @BeforeMethod}. The default does nothing.
   *
   * <p>Only one of {@code testClass}, {@code testConstructor} and {@code testMethod} is not {@code
   * null}.
   *
   * @param annotation the annotation to change.
   * @param testClass the class, when TestNG reads the annotation for a class. Otherwise {@code
   *     null}.
   * @param testConstructor the constructor, when TestNG reads the annotation for a constructor.
   *     Otherwise {@code null}.
   * @param testMethod the method, when TestNG reads the annotation for a method. Otherwise {@code
   *     null}.
   */
  default void transform(
      IConfigurationAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor testConstructor,
      @Nullable Method testMethod) {
    // not implemented
  }

  /**
   * Changes a {@code @DataProvider} annotation. The default does nothing.
   *
   * @param annotation the annotation to change.
   * @param method the method that has the annotation.
   */
  default void transform(IDataProviderAnnotation annotation, Method method) {
    // not implemented
  }

  /**
   * Changes a {@code @Factory} annotation. The default does nothing.
   *
   * @param annotation the annotation to change.
   * @param method the method that has the annotation, or {@code null} when the annotation is on a
   *     constructor.
   */
  default void transform(IFactoryAnnotation annotation, @Nullable Method method) {
    // not implemented
  }

  /**
   * Changes a {@code @Listeners} annotation. The default does nothing.
   *
   * @param annotation the annotation to change.
   * @param testClass the class that TestNG reads the annotation for. The annotation can be on a
   *     superclass or an interface of that class.
   */
  default void transform(IListenersAnnotation annotation, Class<?> testClass) {
    // not implemented
  }
}
