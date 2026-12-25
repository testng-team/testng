package org.testng.internal.instance;

import org.testng.ITestObjectFactory;

/**
 * Builds the {@link IObjectDispenser} that TestNG uses to create objects, with Guice when needed.
 */
public final class Dispenser {

  private Dispenser() {
    // Do not create instances of this class.
  }

  /**
   * Returns a new dispenser. It tries Guice first. When Guice does not apply, it uses the object
   * factory.
   *
   * @param objectFactory the factory that creates the objects when Guice does not apply.
   * @return the dispenser.
   */
  public static IObjectDispenser newInstance(ITestObjectFactory objectFactory) {
    return new GuiceBasedObjectDispenser(new SimpleObjectDispenser(objectFactory));
  }
}
