package org.testng;

/**
 * A test instance together with its class. A {@code @Factory} method can return an array of these
 * objects in place of an {@code Object[]}. Then the instances can be dynamic proxies or mock
 * objects, and TestNG still knows the class to read the annotations from.
 *
 * @param <T> the type of the test class.
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 */
public interface IInstanceInfo<T> {

  /**
   * Returns the test instance.
   *
   * @return the object that TestNG calls the test methods on.
   */
  T getInstance();

  /**
   * Returns the class that TestNG reads the TestNG annotations from.
   *
   * @return the test class.
   */
  Class<T> getInstanceClass();
}
