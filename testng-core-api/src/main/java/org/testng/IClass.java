package org.testng;

import org.jspecify.annotations.Nullable;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlTest;

/** A test class, with its instances. */
public interface IClass {

  /**
   * Returns the name of the Java class.
   *
   * @return the full name of the class.
   */
  String getName();

  /**
   * Returns the {@code <test>} tag of this class.
   *
   * @return the tag, or {@code null} when the class has none.
   */
  @Nullable
  XmlTest getXmlTest();

  /**
   * Returns a {@code <class>} tag that names this class.
   *
   * @return the tag, or {@code null} when no tag names the class.
   */
  @Nullable
  XmlClass getXmlClass();

  /**
   * Returns the test name of this class. TestNG can take the name from {@link ITest#getTestName()}
   * of an instance, or from the {@code testName} of a {@code @Test} annotation on the class.
   *
   * @return the test name, or {@code null}.
   */
  @Nullable
  String getTestName();

  /**
   * Returns the Java class.
   *
   * @return the class.
   */
  Class<?> getRealClass();

  /**
   * Returns the instances on which TestNG calls the test methods. Without a {@code @Factory}, this
   * is usually one instance.
   *
   * @param create a value that the implementation passes on when it creates an instance.
   * @return the instances.
   * @deprecated Call {@link ITestNGMethod#getInstance()} on each test method of the class. TestNG
   *     9.0 removes this method.
   */
  @Deprecated(forRemoval = true, since = "7.10.0")
  Object[] getInstances(boolean create);

  /**
   * @deprecated Read the instances with {@link ITestNGMethod#getInstance()}. TestNG 9.0 removes
   *     this method.
   */
  @Deprecated(forRemoval = true, since = "7.10.0")
  long @Nullable [] getInstanceHashCodes();
}
