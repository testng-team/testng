package org.testng;

import com.google.inject.Module;
import org.jspecify.annotations.Nullable;

/**
 * Creates a Guice module for a test class. The {@code moduleFactory} attribute of the
 * {@code @Guice} annotation names the factory. So different test classes can use different modules.
 */
public interface IModuleFactory {

  /**
   * Creates the Guice module for a test class.
   *
   * @param context the test context, or {@code null} when TestNG has none.
   * @param testClass the class that TestNG creates with Guice.
   * @return the module that TestNG can add to the injector of the class.
   */
  Module createModule(@Nullable ITestContext context, Class<?> testClass);
}
