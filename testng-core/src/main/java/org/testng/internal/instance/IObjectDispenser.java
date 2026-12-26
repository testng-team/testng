package org.testng.internal.instance;

import org.jspecify.annotations.Nullable;
import org.testng.internal.objects.pojo.CreationAttributes;

/**
 * Creates some of the objects that TestNG needs, such as test classes, listeners and retry
 * analyzers. The dispensers form a chain. A dispenser can pass a request to the next one. Each
 * dispenser decides which requests it passes on. {@link Dispenser} builds the chain.
 */
public interface IObjectDispenser {

  /**
   * The name of the {@link org.testng.ITestContext} attribute that keeps the Guice injectors of a
   * {@code <test>}. {@code TestRunner} removes the attribute at the end of {@code afterRun}.
   */
  String GUICE_HELPER = "testng.guice-helper";

  /**
   * Creates an object.
   *
   * @param attributes the classes and the context of the object.
   * @return the object, or {@code null}. A dispenser can also throw an exception when it cannot
   *     create the object.
   */
  @Nullable
  Object dispense(CreationAttributes attributes);

  /**
   * Sets the dispenser that gets the requests that this one passes on. The last dispenser of the
   * chain throws {@link UnsupportedOperationException}.
   *
   * @param dispenser the next dispenser.
   */
  void setNextDispenser(IObjectDispenser dispenser);
}
