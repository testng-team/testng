package org.testng;

import com.google.inject.Injector;
import com.google.inject.Module;
import com.google.inject.Stage;
import org.jspecify.annotations.Nullable;

/**
 * Creates the Guice injectors of TestNG, for example for the {@code @Guice} test classes.
 *
 * <p>To use a factory of your own, call {@code TestNG.setInjectorFactory}, or use the command line
 * option {@code -dependencyinjectorfactory}.
 */
public interface IInjectorFactory {

  /**
   * The factory that {@link ITestContext#getInjectorFactory()} returns by default.
   *
   * <p>Its {@code getInjector} method throws {@link UnsupportedOperationException}. So a test
   * context that runs {@code @Guice} test classes must override {@code getInjectorFactory()}.
   */
  IInjectorFactory NONE =
      new IInjectorFactory() {
        @Override
        public Injector getInjector(@Nullable Injector parent, Stage stage, Module... modules) {
          throw new UnsupportedOperationException(
              "This ITestContext names no injector factory. Override getInjectorFactory() to"
                  + " inject a @Guice test class through it.");
        }

        @Override
        public String toString() {
          return "NONE";
        }
      };

  /**
   * Creates a Guice injector.
   *
   * @param parent the parent injector, or {@code null} for an injector with no parent.
   * @param stage the Guice stage. The {@code guice-stage} attribute of the suite sets it. The
   *     default is {@link Stage#DEVELOPMENT}.
   * @param modules the Guice modules of the new injector.
   * @return the injector. The default implementation throws {@link UnsupportedOperationException}.
   */
  default Injector getInjector(@Nullable Injector parent, Stage stage, Module... modules) {
    throw new UnsupportedOperationException("Not implemented");
  }
}
