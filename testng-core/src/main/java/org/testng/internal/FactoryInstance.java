package org.testng.internal;

import org.testng.IFactory;
import org.testng.IFactoryInstance;

/**
 * Describes one instance that a {@code @Factory} created, for users of TestNG.
 *
 * <p>This is the only object that holds the factory data of the instance. {@link ParameterInfo} and
 * {@link LazyParameterInfo} read it from here, and keep no copy.
 */
public final class FactoryInstance implements IFactoryInstance {

  private final int index;
  private final Object[] parameters;
  private final IFactory factory;

  FactoryInstance(int index, Object[] parameters, IFactory factory) {
    this.index = index;
    // Keep a copy. An Iterator<Object[]> data provider can return the same array for every row.
    // A listener reads getParameters() long after the data provider has moved on. Without the
    // copy, each instance of such a factory would report the last row.
    this.parameters = parameters.clone();
    this.factory = factory;
  }

  @Override
  public int getIndex() {
    return index;
  }

  @Override
  public Object[] getParameters() {
    return parameters.clone();
  }

  @Override
  public IFactory getFactory() {
    return factory;
  }

  /**
   * Returns the copy of the parameters that this object keeps, not a new copy as {@link
   * #getParameters()} does. {@link IParameterInfo#getParameters()} uses it, because that method
   * returns the array itself, as it did in 7.12.0.
   */
  Object[] rawParameters() {
    return parameters;
  }
}
