package org.testng.internal.invokers;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConfigurationMethod;
import org.testng.internal.IInstanceIdentity;
import org.testng.internal.ITestClassConfigInfo;
import org.testng.internal.Utils;
import org.testng.internal.WrappedTestNGMethod;
import org.testng.xml.XmlTest;

/** Helper methods that pick the configuration methods to run around a test method. */
class TestNgMethodUtils {

  private TestNgMethodUtils() {
    // A class of static methods. Do not create instances of it.
  }

  /**
   * Tells whether a method is a configuration method. The before-groups and after-groups methods do
   * not count.
   *
   * @param method the method to check.
   * @return {@code true} for a suite, test, class or method configuration method.
   */
  static boolean isConfigurationMethod(ITestNGMethod method) {
    return isConfigurationMethod(method, false);
  }

  /**
   * Tells whether a method is a configuration method.
   *
   * @param method the method to check.
   * @param includeGroupConfigs {@code true} to count the before-groups and after-groups methods
   *     too.
   * @return {@code true} for a configuration method.
   */
  private static boolean isConfigurationMethod(ITestNGMethod method, boolean includeGroupConfigs) {
    boolean flag =
        method.isBeforeMethodConfiguration()
            || method.isAfterMethodConfiguration()
            || method.isBeforeTestConfiguration()
            || method.isAfterTestConfiguration()
            || method.isBeforeClassConfiguration()
            || method.isAfterClassConfiguration()
            || method.isBeforeSuiteConfiguration()
            || method.isAfterSuiteConfiguration();
    if (includeGroupConfigs) {
      flag = flag || method.isBeforeGroupsConfiguration() || method.isAfterGroupsConfiguration();
    }
    return flag;
  }

  /**
   * Tells whether a method is a configuration method, the group methods included, and the list
   * holds it.
   *
   * @param method the method to check.
   * @param methods the list to look in.
   * @return {@code true} when both are true.
   */
  private static boolean containsConfigurationMethod(
      ITestNGMethod method, List<ITestNGMethod> methods) {
    return isConfigurationMethod(method, true) && methods.contains(method);
  }

  static ITestNGMethod[] filterBeforeTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate) {
    return filterBeforeTestMethods(instance, testClass, predicate, null);
  }

  static ITestNGMethod[] filterBeforeTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate,
      @Nullable UUID instanceId) {
    return filterMethods(instance, testClass, methodsFor(testClass, instanceId, true), predicate);
  }

  static ITestNGMethod[] filterAfterTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate) {
    return filterAfterTestMethods(instance, testClass, predicate, null);
  }

  static ITestNGMethod[] filterAfterTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate,
      @Nullable UUID instanceId) {
    return filterMethods(instance, testClass, methodsFor(testClass, instanceId, false), predicate);
  }

  /**
   * Returns the before-method or after-method methods to filter. {@link
   * ITestClass#getBeforeTestMethods()} and {@link ITestClass#getAfterTestMethods()} hold the
   * methods of each {@code @Factory} instance. The index of {@link ITestClassConfigInfo} holds
   * those of one instance, but only when the test class overrides the index method. The default of
   * the interface returns an empty list. If TestNG read that list as the index, an older
   * implementation would lose its before-method and after-method methods.
   */
  private static ITestNGMethod[] methodsFor(
      ITestClass testClass, @Nullable UUID instanceId, boolean before) {
    if (instanceId != null && usesMethodIndex(testClass, before)) {
      ITestClassConfigInfo info = (ITestClassConfigInfo) testClass;
      List<ITestNGMethod> indexed =
          before
              ? info.getInstanceBeforeTestMethods(instanceId)
              : info.getInstanceAfterTestMethods(instanceId);
      return indexed.toArray(ITestNGMethod[]::new);
    }
    return before ? testClass.getBeforeTestMethods() : testClass.getAfterTestMethods();
  }

  /**
   * For each test class type, whether it overrides the two index methods. A {@link ClassValue}
   * drops the answer when the class is unloaded. So the cache does not keep a class in memory.
   */
  private static final ClassValue<boolean[]> METHOD_INDEX =
      new ClassValue<>() {
        @Override
        protected boolean[] computeValue(Class<?> type) {
          return new boolean[] {
            overridesIndex(type, "getInstanceBeforeTestMethods"),
            overridesIndex(type, "getInstanceAfterTestMethods")
          };
        }
      };

  private static boolean usesMethodIndex(ITestClass testClass, boolean before) {
    if (!(testClass instanceof ITestClassConfigInfo)) {
      return false;
    }
    boolean[] support = METHOD_INDEX.get(testClass.getClass());
    return before ? support[0] : support[1];
  }

  private static boolean overridesIndex(Class<?> type, String name) {
    try {
      Method method = type.getMethod(name, UUID.class);
      return method.getDeclaringClass() != ITestClassConfigInfo.class;
    } catch (NoSuchMethodException ex) {
      return false;
    }
  }

  static @Nullable UUID instanceIdOf(ITestNGMethod method) {
    if (method instanceof IInstanceIdentity) {
      return ((IInstanceIdentity) method).getInstanceId();
    }
    return null;
  }

  /**
   * Returns the id to read the index of before-method and after-method methods with. A {@link
   * WrappedTestNGMethod} around a method that is not a {@link BaseTestMethod} makes up a new id, so
   * that the graph can hold a copy of the method. That id is not a key of the index. So this method
   * returns {@code null}, and the caller uses the methods of each instance.
   */
  static @Nullable UUID configInstanceId(ITestNGMethod method) {
    if (method instanceof WrappedTestNGMethod
        && !((WrappedTestNGMethod) method).hasDelegatedInstanceId()) {
      return null;
    }
    return instanceIdOf(method);
  }

  /**
   * Keeps the methods that the predicate accepts for the class and whose instance equals the
   * instance. With a {@code null} instance, the instance does not matter. It keeps a configuration
   * method only once.
   *
   * @return the methods that it keeps.
   */
  static ITestNGMethod[] filterMethods(
      @Nullable Object instance,
      @Nullable IClass testClass,
      ITestNGMethod[] methods,
      BiPredicate<ITestNGMethod, IClass> predicate) {
    List<ITestNGMethod> vResult = new ArrayList<>();
    for (ITestNGMethod tm : methods) {
      String msg;
      if ((predicate.test(tm, testClass) && isSameInstance(tm, instance))
          && !TestNgMethodUtils.containsConfigurationMethod(tm, vResult)) {
        msg = Utils.getVerbose() < 10 ? "" : "Keeping method " + tm + " for class " + testClass;
        vResult.add(tm);
      } else {
        msg =
            Utils.getVerbose() < 10 ? "" : "Filtering out method " + tm + " for class " + testClass;
      }
      Utils.log("Invoker " + Thread.currentThread().hashCode(), 10, msg);
    }
    return vResult.toArray(new ITestNGMethod[0]);
  }

  private static boolean isSameInstance(ITestNGMethod tm, @Nullable Object instance) {
    if (instance == null) {
      return true;
    }
    // A method with no instance, or no method, does not match an instance.
    Object tmObject = tm == null ? null : tm.getInstance();
    return tmObject != null && instance.equals(tmObject);
  }

  static ITestNGMethod[] filterSetupConfigurationMethods(
      ITestNGMethod tm, ITestNGMethod[] methods) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod m : methods) {
      ConfigurationMethod cm = (ConfigurationMethod) m;
      if (doesSetupMethodPassFirstTimeFilter(cm, tm) && doesConfigMethodPassGroupFilters(cm, tm)) {
        result.add(m);
      }
    }
    return result.toArray(new ITestNGMethod[0]);
  }

  static ITestNGMethod[] filterTeardownConfigurationMethods(
      ITestNGMethod tm, ITestNGMethod[] methods, boolean retrying) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod m : methods) {
      ConfigurationMethod cm = (ConfigurationMethod) m;
      if (doesTeardownMethodPassLastTimeFilter(cm, tm, retrying)
          && doesConfigMethodPassGroupFilters(cm, tm)) {
        result.add(m);
      }
    }
    return result.toArray(new ITestNGMethod[0]);
  }

  /**
   * @param tm the method to check.
   * @return {@code true} when the method has {@code dependsOnMethods}.
   */
  static boolean cannotRunMethodIndependently(ITestNGMethod tm) {
    String[] methods = tm.getMethodsDependedUpon();
    return null != methods && methods.length > 0;
  }

  /**
   * Returns the key of one invocation, for a configuration failure. Pass the {@code
   * invocationCount} that the invocation read when it started, not a new read of {@link
   * ITestNGMethod#getCurrentInvocationCount()}. Parallel workers share that counter, and another
   * invocation can change it. Then a new read can miss the failure that this invocation recorded.
   * For the same reason, pass the row index of the invocation, not {@link
   * ITestNGMethod#getParameterInvocationCount()}.
   */
  static Object getMethodInvocationToken(Object instance, int invocationCount, int parameterIndex) {
    return String.format("%s+%d+%d", instance.toString(), invocationCount, parameterIndex);
  }

  /**
   * Returns the key of a {@code firstTimeOnly} failure. That method runs once for the test method,
   * so each row looks up this key. A key with the row that ran it would hide the failure from the
   * other rows.
   */
  static Object getSharedConfigToken(Object instance) {
    return instance.toString() + "+shared";
  }

  private static boolean doesSetupMethodPassFirstTimeFilter(
      ConfigurationMethod cm, ITestNGMethod tm) {
    if (cm.isFirstTimeOnly() && isPooledInvocationClone(tm)) {
      // This is one invocation of a parallel invocationCount. The firstTimeOnly before-method
      // methods run once before the thread pool, not in the invocation.
      return false;
    }
    return !cm.isFirstTimeOnly() || tm.getCurrentInvocationCount() == 0;
  }

  private static boolean doesTeardownMethodPassLastTimeFilter(
      ConfigurationMethod cm, ITestNGMethod tm, boolean retrying) {
    if (cm.isLastTimeOnly() && isPooledInvocationClone(tm)) {
      // This is one invocation of a parallel invocationCount. The lastTimeOnly after-method
      // methods run once after the thread pool, not in the invocation.
      return false;
    }
    // A retry adds one more invocation, even when the count has reached the invocationCount. So
    // the lastTimeOnly methods wait for the retry.
    return !cm.isLastTimeOnly() || (!retrying && !tm.hasMoreInvocation());
  }

  /**
   * @return the parameters for the class configuration methods that run around {@code tm}: those of
   *     its {@code <class>} tag, with those of the {@code <test>} and the suite, but not those of
   *     its {@code <include>} tag. For a method of another type, those that {@link
   *     ITestNGMethod#findMethodParameters(XmlTest)} finds.
   */
  static Map<String, String> findClassParameters(ITestNGMethod tm, XmlTest xmlTest) {
    if (tm instanceof BaseTestMethod) {
      return ((BaseTestMethod) tm).findClassParameters(xmlTest);
    }
    if (tm instanceof WrappedTestNGMethod) {
      return ((WrappedTestNGMethod) tm).findClassParameters(xmlTest);
    }
    return tm.findMethodParameters(xmlTest);
  }

  /**
   * @return {@code true} when {@code tm} is one invocation of a parallel {@code invocationCount}.
   *     That is one of the clones that {@code TestInvoker.invokePooledTestMethods} runs in its
   *     thread pool. What must happen once for the method happens outside the pool, not in these
   *     invocations. This covers the firstTimeOnly and lastTimeOnly methods, and the report of an
   *     empty data provider.
   */
  static boolean isPooledInvocationClone(ITestNGMethod tm) {
    return tm instanceof BaseTestMethod && ((BaseTestMethod) tm).skipFirstAndLastTimeOnlyConfigs();
  }

  /**
   * Records that {@code tm} found its data provider empty. A data provider whose indices leave out
   * each of its rows counts as empty. It records nothing for a method that is not a {@link
   * BaseTestMethod}.
   */
  static void markEmptyDataProviderSeen(ITestNGMethod tm) {
    if (tm instanceof BaseTestMethod) {
      ((BaseTestMethod) tm).setEmptyDataProviderSeen(true);
    }
  }

  /** @return {@code true} when {@code tm} recorded an empty data provider. */
  static boolean sawEmptyDataProvider(ITestNGMethod tm) {
    return tm instanceof BaseTestMethod && ((BaseTestMethod) tm).emptyDataProviderSeen();
  }

  /**
   * @return the {@code firstTimeOnly} methods of {@code methods} whose group filters accept {@code
   *     tm}. TestNG runs them once, before the thread pool of a parallel invocationCount starts. So
   *     no invocation starts before they finish.
   */
  static ITestNGMethod[] filterFirstTimeOnlySetupMethods(
      ITestNGMethod tm, ITestNGMethod[] methods) {
    return filterTimeOnlyConfigMethods(tm, methods, ConfigurationMethod::isFirstTimeOnly);
  }

  /**
   * @return the {@code lastTimeOnly} methods of {@code methods} whose group filters accept {@code
   *     tm}. TestNG runs them once for a parallel invocationCount, when the wait for its thread
   *     pool ends.
   */
  static ITestNGMethod[] filterLastTimeOnlyTeardownMethods(
      ITestNGMethod tm, ITestNGMethod[] methods) {
    return filterTimeOnlyConfigMethods(tm, methods, ConfigurationMethod::isLastTimeOnly);
  }

  private static ITestNGMethod[] filterTimeOnlyConfigMethods(
      ITestNGMethod tm, ITestNGMethod[] methods, Predicate<ConfigurationMethod> timeScope) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod m : methods) {
      ConfigurationMethod cm = (ConfigurationMethod) m;
      if (timeScope.test(cm) && doesConfigMethodPassGroupFilters(cm, tm)) {
        result.add(m);
      }
    }
    return result.toArray(new ITestNGMethod[0]);
  }

  private static boolean doesConfigMethodPassGroupFilters(
      ConfigurationMethod cm, ITestNGMethod tm) {
    String[] groupFilters = cm.getGroupFilters();
    if (groupFilters.length == 0) {
      return true; // With no group filter, each method passes.
    }
    String[] groups = tm.getGroups();
    if (groups.length == 0) {
      return false; // A method with no group does not pass a filter.
    }
    return !Collections.disjoint(
        new HashSet<>(Arrays.asList(groups)), new HashSet<>(Arrays.asList(groupFilters)));
  }
}
