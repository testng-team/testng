package org.testng;

/**
 * The <code>&#64;Factory</code> that created an instance of a test class.
 *
 * <p>{@link IFactoryInstance#getFactory()} returns it. Its methods need no instance. So they work
 * also before TestNG creates the instance of a lazy factory.
 *
 * @since 7.13.0
 */
public interface IFactory {

  /**
   * Returns the name of the factory.
   *
   * @return the name of a factory method. For a factory constructor, the full name of {@link
   *     #getDeclaringClass()}, because that is the name of a constructor in Java.
   */
  String getName();

  /**
   * Returns the class that declares the factory.
   *
   * @return the class that declares the <code>&#64;Factory</code> method or constructor.
   */
  Class<?> getDeclaringClass();

  /**
   * Tells whether this factory creates its instances only when TestNG needs them.
   *
   * @return true when TestNG creates each instance just before its first configuration or test
   *     method runs. False when TestNG creates the instances while it collects the tests. A factory
   *     method is never lazy.
   * @see org.testng.annotations.Factory#lazy()
   */
  boolean isLazy();
}
