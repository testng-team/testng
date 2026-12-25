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
   * Finds every method and every constructor of a class that has a {@code @Factory} annotation. The
   * methods come first. They include the ones that the class inherits, as {@link
   * MethodDiscovery#getAvailableMethods(Class)} gives them. The constructors are only the ones that
   * the class declares. A disabled factory is in the list too.
   *
   * @param cls the class to search.
   * @param finder finds the annotations.
   * @return the factories, or an empty list when the class has none. There can be more than one.
   */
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
