package org.testng.internal.instance;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Module;
import com.google.inject.Stage;
import org.jspecify.annotations.Nullable;
import org.testng.IInjectorFactory;

/**
 * The default {@link IInjectorFactory}. With no parent, it creates an injector in the given stage.
 * With a parent, it creates a child injector of the parent, and the stage does not apply.
 */
public class GuiceBackedInjectorFactory implements IInjectorFactory {

  @Override
  public Injector getInjector(@Nullable Injector parent, Stage stage, Module... modules) {
    if (parent == null) {
      return Guice.createInjector(stage, modules);
    }
    return parent.createChildInjector(modules);
  }
}
