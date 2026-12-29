package org.testng.internal;

/**
 * Holds a test instance that a {@code @Factory} handed over in the {@link org.testng.IInstanceInfo}
 * form, together with the factory data of the result slot of that factory.
 *
 * <p>TestNG keeps the factory data of the slot, so the class that owns the factory stays part of
 * the run for the methods of the instance. It reads the instance that the {@code IInstanceInfo}
 * carries, so a {@code @Factory} that the instance itself declares initializes with it and is
 * validated against it, and not against this wrapper.
 */
public class InstanceInfoParameterInfo extends ParameterInfo {

  /**
   * Creates the object.
   *
   * @param instance the test instance that the {@code IInstanceInfo} carries.
   * @param factoryInstance the factory data of the result slot that carried the {@code
   *     IInstanceInfo}.
   */
  public InstanceInfoParameterInfo(Object instance, FactoryInstance factoryInstance) {
    super(instance, factoryInstance);
  }
}
