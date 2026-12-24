package org.testng.internal.reflect;

import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.IParameterResolver;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;
import org.testng.internal.Utils;
import org.testng.internal.parameters.ParameterInjector;

/**
 * The parameters of one test method that an {@link IParameterResolver} owns. Such a parameter takes
 * no value from the data provider. An {@link InjectableParameter} takes none either.
 *
 * <p>In one call of {@code Parameters.injectParameters}, all the matchers share one instance. So
 * the number of {@link IParameterResolver#supportsParameter} calls does not depend on which matcher
 * fits. TestNG can build an instance more than once for one invocation, so the contract of {@code
 * supportsParameter} asks for the same answer each time.
 */
public final class ResolvedParameters {

  private static final ResolvedParameters NONE =
      new ResolvedParameters(Collections.emptyMap(), false);

  private final Map<Parameter, Ownership> owners;
  private final boolean placeholders;

  private ResolvedParameters(Map<Parameter, Ownership> owners, boolean placeholders) {
    this.owners = owners;
    this.placeholders = placeholders;
  }

  /**
   * Returns the instance in which no resolver owns a parameter.
   *
   * @return the instance.
   */
  public static ResolvedParameters none() {
    return NONE;
  }

  /**
   * Asks each enabled resolver which parameters it owns.
   *
   * <p>This method does not offer the parameters that {@link ParameterInjector#filter(Parameter[],
   * java.util.Set)} leaves out with all the injectables. It does not offer an {@code Object[]}
   * parameter either. So a resolver can take a {@code Method} parameter that TestNG does not fill
   * in, or a parameter with {@link org.testng.annotations.NoInjection} that is not an {@code
   * Object[]}.
   *
   * @param parameters the parameters of the method.
   * @param method the test method.
   * @param context the context of the {@code <test>}.
   * @param resolvers the resolvers to ask.
   * @return the parameters that the resolvers own.
   * @throws TestNGException if more than one resolver claims the same parameter, or if a resolver
   *     throws while it decides.
   */
  public static ResolvedParameters of(
      Parameter[] parameters,
      ITestNGMethod method,
      ITestContext context,
      Collection<IParameterResolver> resolvers) {
    return of(parameters, method, context, resolvers, false);
  }

  /**
   * Asks the resolvers which parameters they own, as {@link #of} does. So it calls {@link
   * IParameterResolver#supportsParameter}. But it never calls {@link
   * IParameterResolver#resolveParameter}. {@link #resolve} returns {@code null} for each owned
   * parameter instead. TestNG uses it for an invocation that it reports but does not run.
   *
   * @param parameters the parameters of the method.
   * @param method the test method.
   * @param context the context of the {@code <test>}.
   * @param resolvers the resolvers to ask.
   * @return the parameters that the resolvers own.
   * @throws TestNGException if more than one resolver claims the same parameter, or if a resolver
   *     throws while it decides.
   */
  public static ResolvedParameters placeholders(
      Parameter[] parameters,
      ITestNGMethod method,
      ITestContext context,
      Collection<IParameterResolver> resolvers) {
    return of(parameters, method, context, resolvers, true);
  }

  private static ResolvedParameters of(
      Parameter[] parameters,
      ITestNGMethod method,
      ITestContext context,
      Collection<IParameterResolver> resolvers,
      boolean placeholders) {
    if (parameters.length == 0 || resolvers.isEmpty()) {
      return NONE;
    }
    // A resolver can claim only what native injection leaves. The filter of the matchers decides
    // it, so the rules for the first Method parameter and for @NoInjection are the same here.
    Set<Parameter> offered =
        new HashSet<>(
            Arrays.asList(
                ParameterInjector.filter(parameters, InjectableParameter.Assistant.ALL_INJECTS)));
    // Object[] is not an InjectableParameter. But Parameters.INJECTED_TYPES lists it as a type that
    // TestNG fills in, so a resolver cannot claim it.
    offered.removeIf(parameter -> Object[].class.equals(parameter.getType()));
    // owners stays null until a resolver claims a parameter. competing stays null until a second
    // resolver claims the same parameter.
    Map<Parameter, Ownership> owners = null;
    for (int index = 0; index < parameters.length; index++) {
      Parameter parameter = parameters[index];
      if (!offered.contains(parameter)) {
        continue;
      }
      IParameterResolver owner = null;
      List<IParameterResolver> competing = null;
      for (IParameterResolver resolver : resolvers) {
        if (!resolver.isEnabled() || !supports(resolver, parameter, index, method, context)) {
          continue;
        }
        if (owner == null) {
          owner = resolver;
        } else {
          if (competing == null) {
            competing = new ArrayList<>(2);
            competing.add(owner);
          }
          competing.add(resolver);
        }
      }
      if (competing != null) {
        throw new TestNGException(
            "More than one "
                + IParameterResolver.class.getSimpleName()
                + " claims "
                + describe(parameter, index)
                + " of "
                + method.getQualifiedName()
                + ": "
                // Sort the names, so that the message does not depend on the order of the
                // resolvers.
                + competing.stream()
                    .map(resolver -> resolver.getClass().getName())
                    .sorted()
                    .collect(Collectors.joining(", "))
                + ". A parameter can be owned by only one resolver.");
      }
      if (owner != null) {
        if (owners == null) {
          owners = new LinkedHashMap<>();
        }
        owners.put(parameter, new Ownership(owner, index, method, context));
      }
    }
    return owners == null ? NONE : new ResolvedParameters(owners, placeholders);
  }

  private static boolean supports(
      IParameterResolver resolver,
      Parameter parameter,
      int index,
      ITestNGMethod method,
      ITestContext context) {
    try {
      return resolver.supportsParameter(parameter, method, context);
    } catch (RuntimeException | Error cause) {
      throw new TestNGException(
          resolver.getClass().getName()
              + ".supportsParameter() failed for "
              + describe(parameter, index)
              + " of "
              + method.getQualifiedName(),
          cause);
    }
  }

  /**
   * Tells whether no resolver owns a parameter.
   *
   * @return {@code true} when no resolver owns a parameter.
   */
  public boolean isEmpty() {
    return owners.isEmpty();
  }

  /**
   * Tells whether a resolver owns the parameter.
   *
   * @param parameter the parameter.
   * @return {@code true} when a resolver owns it.
   */
  public boolean owns(Parameter parameter) {
    return owners.containsKey(parameter);
  }

  /**
   * Runs the resolver that owns the parameter, and checks the value against the parameter type. An
   * instance from {@link #placeholders} returns {@code null}, and runs no resolver.
   *
   * @param parameter the parameter.
   * @return the value.
   * @throws TestNGException if no resolver owns the parameter, if the resolver throws, or if it
   *     returns a value that the parameter cannot take.
   */
  public @Nullable Object resolve(Parameter parameter) {
    Ownership ownership = owners.get(parameter);
    if (ownership == null) {
      throw new TestNGException("No resolver owns " + parameter + "; it should not be resolved");
    }
    if (placeholders) {
      return null;
    }
    Object value;
    try {
      value = ownership.resolver.resolveParameter(parameter, ownership.method, ownership.context);
    } catch (RuntimeException | Error cause) {
      throw new TestNGException(
          ownership.resolver.getClass().getName()
              + ".resolveParameter() failed for "
              + describe(parameter, ownership.index)
              + " of "
              + ownership.method.getQualifiedName(),
          cause);
    }
    if (!ReflectionRecipes.isInstanceOf(parameter.getType(), value)) {
      throw new TestNGException(
          ownership.resolver.getClass().getName()
              + " resolved "
              + describe(parameter, ownership.index)
              + " of "
              + ownership.method.getQualifiedName()
              + " to "
              + describeValue(value)
              + ", which is not assignable to "
              + parameter.getType().getName());
    }
    return value;
  }

  /**
   * Describes the value that the resolver returned. It uses {@link Utils#toString}, which does not
   * fail when {@code toString()} throws, and which writes out the elements of an array. See
   * GITHUB-2830.
   */
  private static String describeValue(@Nullable Object value) {
    if (value == null) {
      return "null";
    }
    return value.getClass().getName() + " (" + Utils.toString(value) + ")";
  }

  /**
   * Describes a parameter by its index and type. Its name is {@code argN} unless the class was
   * compiled with {@code -parameters}, so the name is not used.
   */
  private static String describe(Parameter parameter, int index) {
    return "parameter " + index + " [" + parameter.getType().getName() + "]";
  }

  /** The resolver that owns one parameter, and the values that it needs to resolve it. */
  private static final class Ownership {
    private final IParameterResolver resolver;
    private final int index;
    private final ITestNGMethod method;
    private final ITestContext context;

    private Ownership(
        IParameterResolver resolver, int index, ITestNGMethod method, ITestContext context) {
      this.resolver = resolver;
      this.index = index;
      this.method = method;
      this.context = context;
    }
  }
}
