package org.testng.compatibility;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.IRetryAnalyzer;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.IParameterizable;
import org.testng.annotations.ITestOrConfiguration;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.TestResult;
import org.testng.internal.objects.InstanceCreator;

/**
 * Calls the API of the release named by {@code apiBaselineVersion}.
 *
 * <p>When the baseline moves to a release without one of these members, remove that call.
 */
public class LegacyApiConsumer {

  public static ITestOrConfiguration configuration() {
    return new LegacyConfiguration();
  }

  public static IFactoryAnnotation factory() {
    return new LegacyFactory();
  }

  public static ConstructorOrMethod constructorOrMethod(Method method) {
    return new ConstructorOrMethod(method);
  }

  public static ConstructorOrMethod constructorOrMethod(Constructor<?> constructor) {
    return new ConstructorOrMethod(constructor);
  }

  /** Calls the five accessors of 7.13.0 that {@code org.testng.IConstructorOrMethod} also has. */
  public static List<Object> describe(ConstructorOrMethod member) {
    return Arrays.asList(
        member.getMethod(),
        member.getConstructor(),
        member.getName(),
        member.getDeclaringClass(),
        Arrays.asList(member.getParameterTypes()));
  }

  /** A listener is the most common caller of {@code getConstructorOrMethod()}. */
  public static class LegacyListener implements IInvokedMethodListener {
    public final List<List<Object>> members = new ArrayList<>();

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult result) {
      members.add(describe(method.getTestMethod().getConstructorOrMethod()));
    }
  }

  /**
   * Uses {@code TestResult} as published tools do: Carina casts the result in its retry analyzer.
   *
   * <p>This class and {@link LegacyInstances} are nested, so that a class that the JVM does not
   * find fails only their own tests.
   */
  public static class LegacyRetryAnalyzer implements IRetryAnalyzer {
    private int retries;

    @Override
    public boolean retry(ITestResult result) {
      return retries++ < 1 && ((TestResult) result).getParameterIndex() == 0;
    }
  }

  /** Copies the attributes of a result with the static method of {@code TestResult}. */
  public static class LegacyResultCopier implements ITestListener {
    private final ITestResult copy;

    public LegacyResultCopier(ITestResult copy) {
      this.copy = copy;
    }

    @Override
    public void onTestSuccess(ITestResult result) {
      TestResult.copyAttributes(result, copy);
    }
  }

  /** Creates objects as the Zebrunner agent does, with {@code InstanceCreator}. */
  public static class LegacyInstances {
    public static Object fromAMethodReference(Class<?> type) {
      Function<Class<?>, Object> creator = InstanceCreator::newInstance;
      return creator.apply(type);
    }

    public static Object fromAClass(Class<?> type, Object... arguments) {
      return InstanceCreator.newInstance(type, arguments);
    }

    public static Object fromAName(String type, Object... arguments) {
      return InstanceCreator.newInstance(type, arguments);
    }

    public static Object fromAConstructor(Constructor<?> constructor, Object... arguments) {
      return InstanceCreator.newInstance(constructor, arguments);
    }
  }

  /** A subclass whose own method has the name and the type of one that 8.0 adds. */
  public static class LegacyMember extends ConstructorOrMethod {
    public LegacyMember(Method method) {
      super(method);
    }

    public Executable getExecutable() {
      throw unused();
    }
  }

  /**
   * An implementation of {@code ITestNGMethod} that builds the internal type. It is an interface,
   * so that the test can make a proxy of it and does not write the other sixty methods.
   */
  public interface LegacyTestMethod extends ITestNGMethod {
    @Override
    default ConstructorOrMethod getConstructorOrMethod() {
      return new ConstructorOrMethod(getRealClass().getMethods()[0]);
    }
  }

  private static UnsupportedOperationException unused() {
    return new UnsupportedOperationException("Not used by the compatibility consumer");
  }

  private abstract static class LegacyParameterizable implements IParameterizable {
    @Override
    public boolean getEnabled() {
      throw unused();
    }

    @Override
    public void setEnabled(boolean enabled) {
      throw unused();
    }
  }

  private static class LegacyConfiguration extends LegacyParameterizable
      implements ITestOrConfiguration {
    @Override
    public long getTimeOut() {
      throw unused();
    }

    @Override
    public void setTimeOut(long timeOut) {
      throw unused();
    }

    @Override
    public String[] getGroups() {
      throw unused();
    }

    @Override
    public void setGroups(String[] groups) {
      throw unused();
    }

    @Override
    public String[] getDependsOnGroups() {
      throw unused();
    }

    @Override
    public void setDependsOnGroups(String[] groups) {
      throw unused();
    }

    @Override
    public String[] getDependsOnMethods() {
      throw unused();
    }

    @Override
    public void setDependsOnMethods(String[] methods) {
      throw unused();
    }

    @Override
    public String getDescription() {
      throw unused();
    }

    @Override
    public void setDescription(String description) {
      throw unused();
    }
  }

  private static class LegacyFactory extends LegacyParameterizable implements IFactoryAnnotation {
    @Override
    public List<Integer> getIndices() {
      throw unused();
    }

    @Override
    public void setIndices(List<Integer> indices) {
      throw unused();
    }

    @Override
    public String getDataProvider() {
      throw unused();
    }

    @Override
    public void setDataProvider(String dataProvider) {
      throw unused();
    }

    @Override
    public Class<?> getDataProviderClass() {
      throw unused();
    }

    @Override
    public void setDataProviderClass(Class<?> dataProviderClass) {
      throw unused();
    }

    @Override
    public String getDataProviderDynamicClass() {
      throw unused();
    }

    @Override
    public void setDataProviderDynamicClass(String dataProviderClass) {
      throw unused();
    }
  }
}
