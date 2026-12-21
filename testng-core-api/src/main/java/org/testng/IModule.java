package org.testng;

import com.google.inject.Module;

/**
 * Gives a Guice module that TestNG can add to the injector of each class with a {@code @Guice}
 * annotation.
 *
 * <p>TestNG finds the implementations with {@link java.util.ServiceLoader}.
 */
public interface IModule {

  /**
   * Returns the Guice module.
   *
   * @return the module.
   */
  Module getModule();
}
