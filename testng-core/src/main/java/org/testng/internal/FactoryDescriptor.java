package org.testng.internal;

import org.testng.IFactory;

/**
 * Describes a {@code @Factory} for each instance that a {@link FactoryMethod} creates. Nobody can
 * change it.
 *
 * <p>Each instance gets this small object, not the {@link FactoryMethod} itself. A {@link
 * FactoryMethod} can change, and it holds the test context and the data provider objects. Each
 * instance keeps its factory for the whole run, so it would keep all of that in memory too.
 */
public final class FactoryDescriptor implements IFactory {

  private final String name;
  private final Class<?> declaringClass;
  private final Class<?> ownerClass;
  private final boolean lazy;

  FactoryDescriptor(ConstructorOrMethod com, boolean lazy, Class<?> ownerClass) {
    this.name = com.getName();
    this.declaringClass = com.getDeclaringClass();
    // The class under scan owns the factory: a factory declared on a superclass runs for the
    // subclass that inherits it, and the subclass carries the annotations, such as its listeners,
    // that decide whether it is part of the run.
    this.ownerClass = ownerClass != null ? ownerClass : declaringClass;
    this.lazy = lazy;
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public Class<?> getDeclaringClass() {
    return declaringClass;
  }

  /** Returns the class that owns the factory: the class under scan that the factory runs for. */
  public Class<?> getOwnerClass() {
    return ownerClass;
  }

  @Override
  public boolean isLazy() {
    return lazy;
  }

  @Override
  public String toString() {
    return declaringClass.getName() + "." + name + (lazy ? " (lazy)" : "");
  }
}
