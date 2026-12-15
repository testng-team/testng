package org.testng.internal.objects.pojo;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.xml.XmlTest;

/**
 * The details that TestNG needs to create an instance of a test class without Guice: the
 * constructor parameters, the enclosing instance of an inner class, and the error to give when
 * there is no instance.
 */
public class DetailedAttributes {

  private final Class<?> declaringClass;
  private final Map<Class<?>, IClass> classes;
  private final XmlTest xmlTest;
  private final IAnnotationFinder finder;
  private final boolean create;
  private final @Nullable String errorMsgPrefix;

  /**
   * Creates the details.
   *
   * @param declaringClass the test class to create.
   * @param classes the test classes of the class finder, by Java class. TestNG looks up the
   *     enclosing class of an inner class here. When the map does not have it, TestNG creates a new
   *     instance of that class.
   * @param xmlTest the {@code <test>}. It gives the values for a {@code @Parameters} constructor,
   *     and the name for a constructor that takes a {@code String}.
   * @param finder the finder that reads the annotations of the constructors.
   * @param create {@code true} to throw an exception on some of the paths that give no instance.
   *     {@code SimpleObjectDispenser.createInstance} decides which paths.
   * @param errorMsgPrefix a text to add to that exception as the root cause, or {@code null}.
   */
  public DetailedAttributes(
      Class<?> declaringClass,
      Map<Class<?>, IClass> classes,
      XmlTest xmlTest,
      IAnnotationFinder finder,
      boolean create,
      @Nullable String errorMsgPrefix) {
    this.declaringClass = declaringClass;
    this.classes = classes;
    this.xmlTest = xmlTest;
    this.finder = finder;
    this.create = create;
    this.errorMsgPrefix = errorMsgPrefix;
  }

  /**
   * Returns the test class to create.
   *
   * @return the test class.
   */
  public Class<?> getDeclaringClass() {
    return declaringClass;
  }

  /**
   * Returns the test classes of the class finder, by Java class.
   *
   * @return the test classes.
   */
  public Map<Class<?>, IClass> getClasses() {
    return classes;
  }

  /**
   * Returns the {@code <test>}.
   *
   * @return the {@code <test>}.
   */
  public XmlTest getXmlTest() {
    return xmlTest;
  }

  /**
   * Returns the finder that reads the annotations of the constructors.
   *
   * @return the finder.
   */
  public IAnnotationFinder getFinder() {
    return finder;
  }

  /**
   * Tells whether TestNG throws an exception on some of the paths that give no instance. {@code
   * SimpleObjectDispenser.createInstance} decides which paths.
   *
   * @return {@code true} to throw the exception.
   */
  public boolean isCreate() {
    return create;
  }

  /**
   * Returns the text that TestNG adds to the exception as the root cause.
   *
   * @return the text, or {@code null}.
   */
  public @Nullable String getErrorMsgPrefix() {
    return errorMsgPrefix;
  }
}
