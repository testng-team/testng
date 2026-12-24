package org.testng.internal.parameters;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.annotations.NoInjection;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.reflect.InjectableParameter;
import org.testng.internal.reflect.MethodMatcherException;
import org.testng.internal.reflect.ResolvedParameters;
import org.testng.log4testng.Logger;
import org.testng.xml.XmlTest;

/** Adds the values that TestNG injects to the arguments of a method or a constructor. */
public final class ParameterInjector {

  private static final Logger LOGGER = Logger.getLogger(ParameterInjector.class);

  private ParameterInjector() {}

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
      final Parameter[] parameters, final @Nullable Set<InjectableParameter> filters) {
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
      final @Nullable Set<InjectableParameter> filters,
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
      final @Nullable Set<InjectableParameter> filters,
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
      final @Nullable Set<InjectableParameter> filters,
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
      final @Nullable Set<InjectableParameter> filters,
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
            MethodMatcherException.generateConstructorMessage(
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
      final @Nullable Set<InjectableParameter> filters,
      final Object[] args,
      final Constructor<?> constructor,
      final @Nullable ITestContext context,
      final @Nullable ITestResult testResult) {
    return nativelyInject(
        parameters, filters, ResolvedParameters.none(), args, constructor, context, testResult);
  }

  private static boolean canInject(
      final Parameter parameter, final InjectableParameter injectableParameter) {
    if (parameter == null || parameter.isAnnotationPresent(NoInjection.class)) {
      return false;
    }
    final Class<?> type = parameter.getType();
    switch (injectableParameter) {
      case CURRENT_TEST_METHOD:
        return type == Method.class;
      case ITEST_CONTEXT:
        return isOrLists(type, ITestContext.class);
      case ITEST_RESULT:
        return isOrLists(type, ITestResult.class);
      case XML_TEST:
        return XmlTest.class.isAssignableFrom(type);
      default:
        return false;
    }
  }

  /**
   * Tells whether a type is the given interface, or lists it in its own {@code implements} or
   * {@code extends} clause. An interface that the type inherits does not count.
   */
  private static boolean isOrLists(final Class<?> type, final Class<?> reference) {
    return type == reference || Arrays.asList(type.getInterfaces()).contains(reference);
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
