package org.testng.internal.instance;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.ITestObjectFactory;
import org.testng.TestNGException;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.IParametersAnnotation;
import org.testng.internal.IObject;
import org.testng.internal.IParameterInfo;
import org.testng.internal.Parameters;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.objects.pojo.BasicAttributes;
import org.testng.internal.objects.pojo.CreationAttributes;
import org.testng.internal.objects.pojo.DetailedAttributes;
import org.testng.util.Strings;
import org.testng.xml.XmlTest;

/** The last dispenser of the chain. It creates objects with the object factory, without Guice. */
class SimpleObjectDispenser implements IObjectDispenser {

  private final ITestObjectFactory objectFactory;

  SimpleObjectDispenser(ITestObjectFactory objectFactory) {
    this.objectFactory = objectFactory;
  }

  @Override
  public void setNextDispenser(IObjectDispenser dispenser) {
    // This dispenser is the last one of the chain, so it takes no next dispenser.
    throw new UnsupportedOperationException(
        "Cannot allow adding any further downstream object dispensers.");
  }

  @Override
  public @Nullable Object dispense(CreationAttributes attributes) {
    DetailedAttributes detailed = attributes.getDetailedAttributes();
    if (detailed != null) {
      return createInstance(
          detailed.getDeclaringClass(),
          detailed.getClasses(),
          detailed.getXmlTest(),
          detailed.getFinder(),
          objectFactory,
          detailed.isCreate(),
          detailed.getErrorMsgPrefix());
    }
    BasicAttributes basic = attributes.getBasicAttributes();
    if (basic == null) {
      throw new TestNGException("Encountered problems in creating instances.");
    }
    if (basic.getRawClass() == null) {
      try {
        // Each caller gives a test class or a raw class. See GuiceBasedObjectDispenser.
        return objectFactory.newInstance(
            Objects.requireNonNull(basic.getTestClass()).getRealClass());
      } catch (TestNGException e) {
        return null;
      }
    }
    return objectFactory.newInstance(basic.getRawClass());
  }

  /*
   * Creates an instance of the given class. It returns null for a @Factory constructor, because the
   * factory creates the instances. An exception from a @Parameters constructor, such as an
   * IllegalArgumentException for a value that the constructor cannot take, becomes a
   * TestNGException. See GITHUB-3807. On the other paths, when there is no instance and create is
   * true, it throws a TestNGException.
   */
  static <T> @Nullable T createInstance(
      Class<T> declaringClass,
      Map<Class<?>, IClass> classes,
      XmlTest xmlTest,
      IAnnotationFinder finder,
      ITestObjectFactory objectFactory,
      boolean create,
      @Nullable String errorMsgPrefix) {
    T result = null;

    try {
      Constructor<T> constructor = findAnnotatedConstructor(finder, declaringClass);
      if (null != constructor) {
        // A constructor with @Parameters or @Factory.
        if (finder.findAnnotation(constructor, IFactoryAnnotation.class) != null) {
          // The @Factory constructor creates the instances, not this method.
          return null;
        }
        result =
            instantiateUsingParameterizedConstructor(finder, constructor, xmlTest, objectFactory);
      } else {
        // No such constructor. Use the constructor with no parameters, or the one that takes a
        // String. For an inner class, the first one takes the enclosing instance.
        result =
            instantiateUsingDefaultConstructor(declaringClass, classes, xmlTest, objectFactory);
      }
    } catch (TestNGException ex) {
      throw ex;
    } catch (NoSuchMethodException ex) {
      // A constructor was not found. The result stays null.
    } catch (Throwable cause) {
      // Wrap any other error.
      throw new TestNGException(
          "An error occurred while instantiating class "
              + declaringClass.getName()
              + ": "
              + cause.getMessage(),
          cause);
    }

    if (result == null && create) {
      String suffix = "instantiated";
      if (!Modifier.isPublic(declaringClass.getModifiers())) {
        suffix += "/accessed.";
      }
      if (Strings.isNotNullAndNotEmpty(errorMsgPrefix)) {
        suffix = suffix + ". Root cause: " + errorMsgPrefix;
      }
      throw new TestNGException(
          "An error occurred while instantiating class "
              + declaringClass.getName()
              + ". "
              + "Check to make sure it can be "
              + suffix);
    }

    return result;
  }

  private static <T> @Nullable T instantiateUsingParameterizedConstructor(
      IAnnotationFinder finder,
      Constructor<T> constructor,
      XmlTest xmlTest,
      ITestObjectFactory objectFactory) {
    IParametersAnnotation parametersAnnotation =
        finder.findAnnotation(constructor, IParametersAnnotation.class);
    if (parametersAnnotation == null) {
      // A safety check. findAnnotatedConstructor returns only a constructor with @Parameters or
      // @Factory, and createInstance does not call this method for a @Factory constructor.
      return null;
    }
    String[] parameterNames = parametersAnnotation.getValue();
    Object[] parameters =
        Parameters.createInstantiationParameters(
            constructor,
            "@Parameters",
            finder,
            parameterNames,
            xmlTest.getAllParameters(),
            xmlTest.getSuite());
    return objectFactory.newInstance(constructor, parameters);
  }

  private static <T> T instantiateUsingDefaultConstructor(
      Class<T> declaringClass,
      Map<Class<?>, IClass> classes,
      XmlTest xmlTest,
      ITestObjectFactory factory)
      throws NoSuchMethodException {
    // The constructor of an inner class, that is a nested class that is not static, takes the
    // enclosing instance as a hidden parameter.
    Class<?>[] parameterTypes = new Class[0];
    Object[] parameters = new Object[0];
    Class<?> ec = declaringClass.getEnclosingClass();
    boolean isStatic = 0 != (declaringClass.getModifiers() & Modifier.STATIC);

    // Add the enclosing instance only for a nested class that is not static.
    if ((null != ec) && !isStatic) {
      parameterTypes = new Class[] {ec};
      parameters = new Object[] {computeParameters(classes, ec, factory)};
    } // End of the inner class case.

    Constructor<T> ct;
    try {
      ct = declaringClass.getDeclaredConstructor(parameterTypes);
    } catch (NoSuchMethodException ex) {
      ct = declaringClass.getDeclaredConstructor(String.class);
      parameters = new Object[] {xmlTest.getName()};
    }
    ct.setAccessible(true);
    return Objects.requireNonNull(
        factory.newInstance(ct, parameters), "the object factory produced an instance");
  }

  private static Object computeParameters(
      Map<Class<?>, IClass> classes, Class<?> ec, ITestObjectFactory factory)
      throws NoSuchMethodException {
    // Find an instance of the enclosing class. When it is not a test class, create one. When it is
    // a test class, use the first instance that IObject.objects returns. IObject.objects can
    // create that instance. For an instance from a @Factory, it returns an IParameterInfo in place
    // of the instance. This takes the instance out of the IParameterInfo. See GITHUB-3808. When
    // IObject.objects returns none, look up the public constructor of the enclosing class that
    // takes an instance of the same class. The call passes no arguments to it.
    IClass enclosingIClass = classes.get(ec);
    if (enclosingIClass == null) {
      return factory.newInstance(ec);
    }
    IObject.IdentifiableObject[] enclosingInstances = IObject.objects(enclosingIClass, false);
    if (enclosingInstances.length == 0) {
      return Objects.requireNonNull(
          factory.newInstance(ec.getConstructor(ec)), "the object factory produced an instance");
    }
    // A @Factory instance is wrapped in an IParameterInfo
    return Objects.requireNonNull(
        IParameterInfo.embeddedInstance(enclosingInstances[0].getInstance()),
        "the enclosing instance");
  }

  /**
   * Returns the first constructor, in the order of {@code getDeclaredConstructors}, that has
   * {@code @Parameters} or {@code @Factory}.
   *
   * @return the constructor, or {@code null} when no constructor has either annotation.
   * @throws TestNGException when {@code @Parameters} names more or fewer values than the
   *     constructor has parameters, or when the constructor needs an injected value.
   */
  private static <T> @Nullable Constructor<T> findAnnotatedConstructor(
      IAnnotationFinder finder, Class<T> declaringClass) {
    Constructor<T>[] constructors = (Constructor<T>[]) declaringClass.getDeclaredConstructors();

    for (Constructor<T> result : constructors) {
      IParametersAnnotation parametersAnnotation =
          finder.findAnnotation(result, IParametersAnnotation.class);
      if (parametersAnnotation != null) {
        // A factory can have one of these types, for example when a data provider row gives it.
        if (finder.findAnnotation(result, IFactoryAnnotation.class) == null) {
          Parameters.rejectInjectedTypes(result);
        }
        String[] parameters = parametersAnnotation.getValue();
        Class<?>[] parameterTypes = result.getParameterTypes();
        if (parameters.length != parameterTypes.length) {
          throw new TestNGException(
              "Parameter count mismatch:  "
                  + result
                  + "\naccepts "
                  + parameterTypes.length
                  + " parameters but the @Parameters annotation declares "
                  + parameters.length);
        }
        return result;
      }

      IFactoryAnnotation factoryAnnotation =
          finder.findAnnotation(result, IFactoryAnnotation.class);
      if (factoryAnnotation != null) {
        return result;
      }
    }

    return null;
  }
}
