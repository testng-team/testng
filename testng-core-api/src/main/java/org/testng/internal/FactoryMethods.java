package org.testng.internal;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.reflect.MethodDiscovery;

/** Finds the {@code @Factory} methods and constructors of a class. */
public final class FactoryMethods {

  private FactoryMethods() {}

  /**
   * For the given class, returns the method annotated with &#64;Factory or null if none is found.
   * This method does not search up the superclass hierarchy. If more than one method is @Factory
   * annotated, a TestNGException is thrown.
   *
   * @param cls The class to search for the @Factory annotation.
   * @param finder The finder (JDK 1.4 or JDK 5.0+) use to search for the annotation.
   * @return the @Factory <CODE>methods</CODE>
   */
  // Code smell: The javadocs for this method says that if more than one Factory method is found
  // an exception is thrown. But the method is not doing that. This needs more investigation for
  // regression side effects before being addressed.
  public static List<ConstructorOrMethod> findDeclaredFactoryMethods(
      Class<?> cls, IAnnotationFinder finder) {
    List<ConstructorOrMethod> result = new ArrayList<>();
    BiConsumer<IFactoryAnnotation, Executable> consumer =
        (f, executable) -> {
          if (f != null) {
            ConstructorOrMethod factory = new ConstructorOrMethod(executable);
            factory.setEnabled(f.getEnabled());
            result.add(factory);
          }
        };

    for (Method method : MethodDiscovery.getAvailableMethods(cls)) {
      IFactoryAnnotation f = finder.findAnnotation(method, IFactoryAnnotation.class);
      consumer.accept(f, method);
    }

    for (Constructor<?> constructor : cls.getDeclaredConstructors()) {
      IFactoryAnnotation f = finder.findAnnotation(constructor, IFactoryAnnotation.class);
      consumer.accept(f, constructor);
    }

    return result;
  }
}
