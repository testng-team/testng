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
   * Returns the instances of this class. Without a {@code @Factory}, this is usually one instance.
   * When a {@code @Factory} created the instances, this method can return internal objects that
   * hold them, in place of the instances.
   *
   * @param create {@code true} to throw an exception in some of the cases where TestNG cannot
   *     create an instance. With {@code false} too, this method can create the instance of a class
   *     that has no {@code @Factory}.
   * @return the instances.
   * @deprecated Call {@link ITestNGMethod#getInstance()} on each test method of the class. The
   *     result is not the same:
   *     <ul>
   *       <li>It is always the test instance, also with a {@code @Factory}.
   *       <li>All the test methods of one instance return the same object. To have each instance
   *           once, compare the objects with {@code ==} and drop the duplicates.
   *       <li>For a lazy {@code @Factory}, the first call runs the constructor. {@code
   *           getInstances} never does. To tell the instances apart without their constructor, use
   *           {@link ITestNGMethod#getFactoryInstance()}.
   *     </ul>
   *     TestNG 9.0 removes this method.
   */
  @Deprecated(forRemoval = true, since = "7.10.0")
  Object[] getInstances(boolean create);

  /**
   * @deprecated Call {@link ITestNGMethod#getInstanceHashCodes()} on a test method of the class,
   *     which returns the same values. To tell the instances of a factory apart, prefer {@link
   *     ITestNGMethod#getFactoryInstance()}. Neither creates a lazy instance. TestNG 9.0 removes
   *     this method.
   */
  @Deprecated(forRemoval = true, since = "7.10.0")
  long @Nullable [] getInstanceHashCodes();
}
