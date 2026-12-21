package org.testng;

/**
 * Describes one test instance that a {@code @Factory} created.
 *
 * <p>{@link ITestResult#getFactoryInstance()} and {@link ITestNGMethod#getFactoryInstance()} return
 * it. For a test class that no factory created, they return an empty {@link java.util.Optional}.
 * They also return an empty one for an instance that a factory method returns in an {@link
 * IInstanceInfo} (GITHUB-3906).
 *
 * <p>The methods of this interface do not read the test instance. So a call does not create a lazy
 * test instance. Listeners and interceptors can call them before TestNG creates the instances.
 *
 * @since 7.13.0
 */
public interface IFactoryInstance {

  /**
   * Returns the place of this instance in the whole output of its factory.
   *
   * <p>The count starts at 0. It includes the instances that the {@code indices} attribute of the
   * factory leaves out. For example, a factory creates four instances, and its {@code indices} are
   * {@code {1, 3}}. Then TestNG keeps two instances, with the indexes 1 and 3, not 0 and 1.
   *
   * @return the place of this instance. An instance keeps the same index. The instances that one
   *     run of the factory creates have different indexes.
   */
  int getIndex();

  /**
   * Returns the arguments of the factory call that created this instance.
   *
   * @return a copy of the arguments. For a factory with a data provider, they are the row of the
   *     data provider. For a factory with no parameters, the array is empty. When one call of a
   *     factory method returns several instances, they all have the same arguments. Then {@link
   *     #getIndex()} tells them apart.
   */
  Object[] getParameters();

  /**
   * Returns the factory that created this instance.
   *
   * @return the factory. It is never {@code null}.
   */
  IFactory getFactory();
}
