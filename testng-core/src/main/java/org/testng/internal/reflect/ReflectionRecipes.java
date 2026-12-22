package org.testng.internal.reflect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.annotations.NoInjection;
import org.testng.internal.RuntimeBehavior;
import org.testng.log4testng.Logger;
import org.testng.xml.XmlTest;

/**
 * Helpers that match the parameters of a method to a set of arguments, and that add the values that
 * TestNG injects.
 *
 * @author <a href="mailto:nitin.matrix@gmail.com">Nitin Verma</a>
 */
public final class ReflectionRecipes {

  private static final Logger LOGGER = Logger.getLogger(ReflectionRecipes.class);

  private static final Map<Class<?>, Class<?>> PRIMITIVE_MAPPING = new HashMap<>();

  /**
   * The boxed types that widen to each primitive type. The keys are the primitive types of {@link
   * #PRIMITIVE_MAPPING}, so a lookup does not return null. A primitive type that nothing widens to
   * maps to an empty list.
   */
  private static final Map<Class<?>, List<Class<?>>> ASSIGNABLE_MAPPING = new HashMap<>();

  static {
    initPrimitiveMapping();
    initAssignableMapping();
    // The code above leaves out the primitive types that nothing widens to. Give them an empty
    // list, so that both maps have the same keys.
    for (final Class<?> primitive : PRIMITIVE_MAPPING.keySet()) {
      ASSIGNABLE_MAPPING.putIfAbsent(primitive, Collections.emptyList());
    }
  }

  private static void initPrimitiveMapping() {
    PRIMITIVE_MAPPING.put(boolean.class, Boolean.class);
    PRIMITIVE_MAPPING.put(byte.class, Byte.class);
    PRIMITIVE_MAPPING.put(short.class, Short.class);
    PRIMITIVE_MAPPING.put(int.class, Integer.class);
    PRIMITIVE_MAPPING.put(long.class, Long.class);
    PRIMITIVE_MAPPING.put(float.class, Float.class);
    PRIMITIVE_MAPPING.put(double.class, Double.class);
    PRIMITIVE_MAPPING.put(char.class, Character.class);
    PRIMITIVE_MAPPING.put(void.class, Void.class);
  }

  private static void initAssignableMapping() {
    ASSIGNABLE_MAPPING.put(
        double.class,
        Arrays.asList(
            Float.class, Long.class, Integer.class, Short.class, Character.class, Byte.class));
    ASSIGNABLE_MAPPING.put(
        float.class,
        Arrays.asList(Long.class, Integer.class, Short.class, Character.class, Byte.class));
    ASSIGNABLE_MAPPING.put(
        long.class, Arrays.asList(Integer.class, Short.class, Character.class, Byte.class));
    ASSIGNABLE_MAPPING.put(int.class, Arrays.asList(Short.class, Character.class, Byte.class));
    ASSIGNABLE_MAPPING.put(short.class, Arrays.asList(Byte.class));
  }

  private ReflectionRecipes() {
    throw new TestNGException("Service is not meant to have instances");
  }

  /**
   * Checks whether a value can be passed to a parameter of the given type. For a primitive type,
   * its boxed type fits, and so do the boxed types that widen to it.
   *
   * @param reference the parameter type.
   * @param object the value. {@code null} fits each type that is not primitive.
   * @return {@code true} when the value fits.
   */
  public static boolean isInstanceOf(final Class<?> reference, final @Nullable Object object) {
    if (object == null) {
      return !reference.isPrimitive();
    }
    boolean isInstanceOf;
    final boolean directInstance = reference.isInstance(object);
    if (!directInstance && reference.isPrimitive()) {
      // Both maps have a key for each primitive type, and the type is primitive. So neither lookup
      // returns null.
      isInstanceOf = Objects.requireNonNull(PRIMITIVE_MAPPING.get(reference)).isInstance(object);
      if (!isInstanceOf) {
        isInstanceOf =
            Objects.requireNonNull(ASSIGNABLE_MAPPING.get(reference)).contains(object.getClass());
      }

    } else {
      isInstanceOf = directInstance;
    }
    return isInstanceOf;
  }

  /**
   * Tells whether a class is the given interface, or lists it directly: in {@code implements} for a
   * class, or in {@code extends} for an interface. It does not check superclasses, or the
   * interfaces that the listed interfaces extend.
   *
   * @param reference the interface.
   * @param clazz the class to check.
   * @return {@code true} when the class is the interface or lists it. {@code false} when {@code
   *     reference} is not an interface.
   */
  public static boolean isOrImplementsInterface(final Class<?> reference, final Class<?> clazz) {
    boolean implementsInterface = false;
    if (reference.isInterface()) {
      if (reference.equals(clazz)) {
        implementsInterface = true;
      } else {
        final Class<?>[] interfaces = clazz.getInterfaces();
        for (final Class<?> interfaceClazz : interfaces) {
          implementsInterface = interfaceClazz.equals(reference);
          if (implementsInterface) {
            break;
          }
        }
      }
    }
    return implementsInterface;
  }

  /**
   * Tells whether a class is the given class or a subclass of it.
   *
   * @param reference the class.
   * @param clazz the class to check.
   * @return {@code true} when the class is the given class or a subclass of it. {@code false} when
   *     {@code reference} is an interface.
   */
  public static boolean isOrExtends(final Class<?> reference, final Class<?> clazz) {
    boolean extendsGiven = false;
    if (clazz != null) {
      if (!reference.isInterface()) {
        if (reference.equals(clazz)) {
          extendsGiven = true;
        } else {
          extendsGiven = isOrExtends(reference, clazz.getSuperclass());
        }
      }
    }
    return extendsGiven;
  }

  /**
   * Returns the types of the parameters.
   *
   * @param parameters the parameters.
   * @return the types, in the same order.
   */
  public static Class<?>[] classesFromParameters(final Parameter[] parameters) {
    final Class<?>[] classes = new Class<?>[parameters.length];
    int i = 0;
    for (final Parameter parameter : parameters) {
      classes[i] = parameter.getType();
      i++;
    }
    return classes;
  }

  /**
   * Returns the parameters of a method.
   *
   * @param method the method, or {@code null}.
   * @return the parameters, or an empty array when {@code method} is {@code null}.
   */
  public static Parameter[] getMethodParameters(final @Nullable Method method) {
    if (method == null) {
      return new Parameter[] {};
    }
    return method.getParameters();
  }

  /**
   * Returns the parameters of a constructor.
   *
   * @param constructor the constructor.
   * @return the parameters, or an empty array when {@code constructor} is {@code null}.
   */
  public static Parameter[] getConstructorParameters(final Constructor<?> constructor) {
    if (constructor == null) {
      return new Parameter[] {};
    }
    return constructor.getParameters();
  }

  /**
   * Checks whether the arguments fit the parameters when the last parameter is an array. See {@link
   * #matchArrayEnding(Class[], Object[])}.
   *
   * @param parameters the parameters.
   * @param param the arguments.
   * @return {@code true} when the arguments fit.
   */
  public static boolean matchArrayEnding(final Parameter[] parameters, final Object[] param) {
    return matchArrayEnding(classesFromParameters(parameters), param);
  }

  /**
   * Checks whether the arguments fit the types when the last type is an array. The first arguments
   * must fit the first types, one to one. Each argument after them must fit the element type of the
   * array, and there must be at least one such argument.
   *
   * <p>For example, the types {@code {A, B, C[]}} fit the arguments {@code {a, b, c1, c2}} as
   * {@code {a, b, {c1, c2}}}. A varargs parameter {@code C...} is the same as {@code C[]}.
   *
   * @param classes the types.
   * @param args the arguments.
   * @return {@code true} when the arguments fit. {@code false} when the last type is not an array.
   */
  public static boolean matchArrayEnding(final Class<?>[] classes, final Object[] args) {
    if (classes.length < 1) {
      return false;
    }
    if (!classes[classes.length - 1].isArray()) {
      return false;
    }
    boolean matching = true;
    int i = 0;
    if (classes.length <= args.length) {
      for (final Class<?> clazz : classes) {
        if (i >= classes.length - 1) {
          break;
        }
        matching = ReflectionRecipes.isInstanceOf(clazz, args[i]);
        i++;
        if (!matching) {
          break;
        }
      }
    } else {
      matching = false;
    }

    if (matching) {
      final Class<?> componentType = classes[classes.length - 1].getComponentType();
      for (; i < args.length; i++) {
        matching = ReflectionRecipes.isInstanceOf(componentType, args[i]);
        if (!matching) {
          break;
        }
      }
    }

    return matching;
  }

  /**
   * Checks whether the arguments fit the parameters one to one. See {@link #exactMatch(Class[],
   * Object[])}.
   *
   * @param parameters the parameters.
   * @param args the arguments.
   * @return {@code true} when the arguments fit.
   */
  public static boolean exactMatch(final Parameter[] parameters, final Object[] args) {
    return exactMatch(classesFromParameters(parameters), args);
  }

  /**
   * Checks whether the arguments fit the types one to one.
   *
   * @param classes the types.
   * @param args the arguments.
   * @return {@code true} when there are as many arguments as types, and each argument fits its
   *     type.
   */
  public static boolean exactMatch(final Class<?>[] classes, final Object[] args) {
    boolean matching = true;
    if (classes.length == args.length) {
      int i = 0;
      for (final Class<?> clazz : classes) {
        matching = ReflectionRecipes.isInstanceOf(clazz, args[i]);
        i++;
        if (!matching) {
          break;
        }
      }
    } else {
      matching = false;
    }
    return matching;
  }

  /**
   * Returns the parameters that are left when the kinds in {@code filters} are left out. For {@link
   * InjectableParameter#CURRENT_TEST_METHOD}, it leaves out only the first {@code Method} parameter
   * that has no {@link NoInjection}. A parameter with {@link NoInjection} stays.
   *
   * <p>For example, with all the kinds, the parameter types {@code (ITestContext, int, Boolean,
   * XmlTest)} give {@code (int, Boolean)}.
   *
   * @param parameters the parameters.
   * @param filters the kinds of parameter to leave out. {@code null} means none.
   * @return the parameters that are left, in order. When there is no filter, {@code parameters}
   *     itself.
   */
  public static Parameter[] filter(
      final Parameter[] parameters, final Set<InjectableParameter> filters) {
    return filter(parameters, filters, ResolvedParameters.none());
  }

  /**
   * Returns the parameters that are left when the kinds in filters are left out. It works as {@link
   * #filter(Parameter[], Set)} does, and also leaves out the parameters that an {@link
   * org.testng.IParameterResolver} owns.
   *
   * @param parameters the parameters.
   * @param filters the kinds of parameter to leave out. {@code null} means none.
   * @param resolved the parameters that a resolver owns.
   * @return the parameters that are left, in order. When there is no filter and no resolver owns a
   *     parameter, {@code parameters} itself.
   */
  public static Parameter[] filter(
      final Parameter[] parameters,
      final Set<InjectableParameter> filters,
      final ResolvedParameters resolved) {
    // A null filter set means no filter. A resolver can own parameters even with no filter, so the
    // loop can run with an empty set.
    final Set<InjectableParameter> injects =
        Objects.requireNonNullElse(filters, InjectableParameter.Assistant.NONE);
    if (injects.isEmpty() && resolved.isEmpty()) {
      return parameters;
    }
    boolean firstMethodFiltered = false;
    final List<Parameter> filterList = new ArrayList<>(parameters.length);
    for (final Parameter parameter : parameters) {
      if (resolved.owns(parameter)) {
        continue;
      }
      boolean omit = false;
      for (final InjectableParameter injectableParameter : injects) {
        omit = canInject(parameter, injectableParameter);
        if (injectableParameter == InjectableParameter.CURRENT_TEST_METHOD) {
          if (omit && !firstMethodFiltered) {
            firstMethodFiltered = true;
          } else {
            omit = false;
          }
        }
        if (omit) {
          break;
        }
      }
      if (!omit) {
        filterList.add(parameter);
      }
    }
    return filterList.toArray(new Parameter[0]);
  }

  /**
   * Builds the arguments to call a method with. For each parameter, in order, it uses the injected
   * value when {@link #filter(Parameter[], Set)} would leave the parameter out. Otherwise, it uses
   * the next value of {@code args}. When {@code args} runs out first, the parameter gets no value,
   * and the result is shorter than {@code parameters}.
   *
   * <p>When {@code args} has values left over, and the result is not {@code args} itself, this
   * method prints a warning. When the system property {@code strictParameterMatch} is {@code true},
   * it throws a {@link MethodMatcherException} instead.
   *
   * @param parameters the parameters.
   * @param filters the kinds of parameter to inject. {@code null} means none.
   * @param args the values from the caller.
   * @param injectionMethod the value for the first {@code Method} parameter that has no {@link
   *     NoInjection}. The warning also names it. It can be {@code null}.
   * @param context the value for an {@code ITestContext} parameter. Its current {@code XmlTest} is
   *     the value for an {@code XmlTest} parameter. It can be {@code null}.
   * @param testResult the value for an {@code ITestResult} parameter, or {@code null}.
   * @return the arguments. When there is no filter, {@code args} itself.
   */
  public static Object[] inject(
      final Parameter[] parameters,
      final Set<InjectableParameter> filters,
      final Object[] args,
      final @Nullable Method injectionMethod,
      final @Nullable ITestContext context,
      final @Nullable ITestResult testResult) {
    return nativelyInject(
        parameters, filters, ResolvedParameters.none(), args, injectionMethod, context, testResult);
  }

  /**
   * Builds the arguments as {@link #inject(Parameter[], Set, Object[], Method, ITestContext,
   * ITestResult)} does. A parameter that an {@link org.testng.IParameterResolver} owns gets its
   * value from {@link ResolvedParameters#resolve}, and takes no value from {@code args}. This
   * method checks for an injected value first, so a resolver does not replace one.
   *
   * @param parameters the parameters.
   * @param filters the kinds of parameter to inject. {@code null} means none.
   * @param resolved the parameters that a resolver owns.
   * @param args the values from the caller.
   * @param injectionMethod the value for the first {@code Method} parameter that has no {@link
   *     NoInjection}. The warning also names it. It can be {@code null}.
   * @param context the value for an {@code ITestContext} parameter. Its current {@code XmlTest} is
   *     the value for an {@code XmlTest} parameter. It can be {@code null}.
   * @param testResult the value for an {@code ITestResult} parameter, or {@code null}.
   * @return the arguments. When there is no filter and no resolver owns a parameter, {@code args}
   *     itself.
   */
  public static Object[] inject(
      final Parameter[] parameters,
      final Set<InjectableParameter> filters,
      final ResolvedParameters resolved,
      final Object[] args,
      final @Nullable Method injectionMethod,
      final @Nullable ITestContext context,
      final @Nullable ITestResult testResult) {
    return nativelyInject(
        parameters, filters, resolved, args, injectionMethod, context, testResult);
  }

  private static Object[] nativelyInject(
      final Parameter[] parameters,
      final Set<InjectableParameter> filters,
      final ResolvedParameters resolved,
      final Object[] args,
      final @Nullable Object injectionMethod,
      final @Nullable ITestContext context,
      final @Nullable ITestResult testResult) {
    final Set<InjectableParameter> injects =
        Objects.requireNonNullElse(filters, InjectableParameter.Assistant.NONE);
    if (injects.isEmpty() && resolved.isEmpty()) {
      return args;
    }
    final ArrayList<Object> arguments = new ArrayList<>(args.length);
    final ListBackedImmutableQueue<Object> queue = new ListBackedImmutableQueue<>(args);
    boolean firstMethodInjected = false;
    for (final Parameter parameter : parameters) {
      boolean inject = false;
      Object injectObject = null;
      for (final InjectableParameter injectableParameter : injects) {
        inject = canInject(parameter, injectableParameter);
        if (inject) {
          switch (injectableParameter) {
            case CURRENT_TEST_METHOD:
              if (!firstMethodInjected) {
                firstMethodInjected = true;
                injectObject = injectionMethod;
              } else {
                inject = false;
              }
              break;
            case ITEST_CONTEXT:
              injectObject = context;
              break;
            case ITEST_RESULT:
              injectObject = testResult;
              break;
            case XML_TEST:
              injectObject = context != null ? context.getCurrentXmlTest() : null;
              break;
            default:
              break;
          }
          if (inject) {
            arguments.add(injectObject);
            break;
          }
        }
      }

      if (!inject && resolved.owns(parameter)) {
        // Native injection comes first, so this does not replace an injected value.
        arguments.add(resolved.resolve(parameter));
        inject = true;
      }

      if (!inject && !queue.backingList.isEmpty()) {
        arguments.add(queue.poll());
      }
    }
    if (!queue.backingList.isEmpty()) {
      String prefix =
          "Missing one or more parameters that are being injected by the data provider. "
              + "Please add the below arguments to the ";
      final String msg;
      if (injectionMethod instanceof Constructor) {
        msg =
            MethodMatcherException.generateMessage(
                prefix + "constructor.",
                (Constructor<?>) injectionMethod,
                queue.backingList.toArray());
      } else if (injectionMethod instanceof Method || injectionMethod == null) {
        msg =
            MethodMatcherException.generateMessage(
                prefix + "method.", (Method) injectionMethod, queue.backingList.toArray());
      } else {
        throw new TestNGException(
            "Injection holder must be a method or constructor, got "
                + injectionMethod.getClass().getName());
      }

      boolean block = RuntimeBehavior.useStrictParameterMatching();
      if (block) {
        throw new MethodMatcherException(msg);
      } else {
        LOGGER.warn(msg);
        // SLF4J drops the message when no provider is on the class path, so print it too.
        System.err.println(":::WARNING:::\n" + msg);
      }
    }
    final Object[] injectedArray = new Object[arguments.size()];
    return arguments.toArray(injectedArray);
  }

  /**
   * Builds the arguments to call a constructor with, as {@link #inject(Parameter[], Set, Object[],
   * Method, ITestContext, ITestResult)} does for a method.
   *
   * @param parameters the parameters.
   * @param filters the kinds of parameter to inject. {@code null} means none.
   * @param args the values from the caller.
   * @param constructor the constructor. The warning names it. It is also the value for the first
   *     {@code Method} parameter that this method fills in.
   * @param context the value for an {@code ITestContext} parameter. Its current {@code XmlTest} is
   *     the value for an {@code XmlTest} parameter. It can be {@code null}.
   * @param testResult the value for an {@code ITestResult} parameter, or {@code null}.
   * @return the arguments. When there is no filter, {@code args} itself.
   */
  public static Object[] inject(
      final Parameter[] parameters,
      final Set<InjectableParameter> filters,
      final Object[] args,
      final Constructor<?> constructor,
      final @Nullable ITestContext context,
      final @Nullable ITestResult testResult) {
    return nativelyInject(
        parameters, filters, ResolvedParameters.none(), args, constructor, context, testResult);
  }

  private static boolean canInject(
      final Parameter parameter, final InjectableParameter injectableParameter) {
    boolean canInject = false;
    if (parameter != null) {
      final boolean inject = !parameter.isAnnotationPresent(NoInjection.class);
      switch (injectableParameter) {
        case CURRENT_TEST_METHOD:
          final boolean isMethod = isOrExtends(Method.class, parameter.getType());
          canInject = inject && isMethod;
          break;
        case ITEST_CONTEXT:
          canInject = inject && isOrImplementsInterface(ITestContext.class, parameter.getType());
          break;
        case ITEST_RESULT:
          canInject = inject && isOrImplementsInterface(ITestResult.class, parameter.getType());
          break;
        case XML_TEST:
          canInject = inject && isOrExtends(XmlTest.class, parameter.getType());
          break;
        default:
          canInject = false;
          break;
      }
    }
    return canInject;
  }

  private static class ListBackedImmutableQueue<T> {
    private final List<T> backingList;

    ListBackedImmutableQueue(final T[] elements) {
      backingList = new ArrayList<>(elements.length);
      Collections.addAll(backingList, elements);
    }

    T poll() {
      if (!backingList.isEmpty()) {
        return backingList.remove(0);
      }
      throw new TestNGException("Queue exhausted");
    }
  }
}
