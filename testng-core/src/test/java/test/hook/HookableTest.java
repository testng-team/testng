package test.hook;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.assertj.core.api.SoftAssertions;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNotInvokedException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;
import test.hook.samples.CallBackSample;
import test.hook.samples.ConfigurableFailureSample;
import test.hook.samples.ConfigurableFailureWithStatusAlteredSample;
import test.hook.samples.ConfigurableSuccessSample;
import test.hook.samples.ConfigurableSuccessWithListenerSample;
import test.hook.samples.HookFailureSample;
import test.hook.samples.HookFailureWithStatusAlteredSample;
import test.hook.samples.HookSuccessDynamicParametersSample;
import test.hook.samples.HookSuccessSample;
import test.hook.samples.HookSuccessTimeoutSample;
import test.hook.samples.HookSuccessTimeoutWithDataProviderSample;
import test.hook.samples.HookSuccessWithListenerSample;
import test.hook.samples.InheritedHookSample;
import test.hook.samples.TimedConfigurableSample;

public class HookableTest extends SimpleBaseTest {

  public static final String HOOK_INVOKED_ATTRIBUTE = "hook";
  public static final String HOOK_METHOD_INVOKED_ATTRIBUTE = "hookMethod";
  public static final String HOOK_METHOD_PARAMS_ATTRIBUTE = "hookParamAttribute";

  @Test(dataProvider = "getTestClasses")
  public void hookSuccess(Class<?> clazz, String flow, boolean assertAttributes) {
    Reporter.log("Running scenario " + flow, true);
    TestNG tng = create(clazz);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedMethodNames()).contains("verify");
    if (!assertAttributes) {
      return;
    }
    SoftAssertions assertions = new SoftAssertions();
    listener
        .getPassed()
        .forEach(
            each -> {
              assertions.assertThat(each.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
              assertions.assertThat(each.getAttribute(HOOK_METHOD_INVOKED_ATTRIBUTE)).isNotNull();
              if (each.getMethod().isDataDriven()) {
                Object[] parameters = (Object[]) each.getAttribute(HOOK_METHOD_PARAMS_ATTRIBUTE);
                assertions.assertThat(parameters).hasSize(1);
                assertions.assertThat(parameters[0]).isInstanceOf(UUID.class);
              }
            });
    assertions.assertAll();
  }

  @DataProvider(name = "getTestClasses")
  public Object[][] getTestClasses() {
    return new Object[][] {
      {HookSuccessSample.class, "Happy Flow", true},
      {
        HookSuccessTimeoutWithDataProviderSample.class,
        "DataProvider Test With Timeouts (GITHUB-599)",
        true
      },
      {HookSuccessTimeoutSample.class, "Regular test With Timeouts (GITHUB-599)", true},
      {HookSuccessDynamicParametersSample.class, "With Dynamic Parameters (GITHUB-862)", false}
    };
  }

  @Test
  public void hookSuccessWithListener() {
    TestNG tng = create(HookSuccessWithListenerSample.class);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedMethodNames()).contains("verify");
    assertThat(listener.getPassed().get(0).getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
  }

  @Test
  public void hookFailure() {
    TestNG tng = create(HookFailureSample.class);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedMethodNames()).isEmpty();
    assertThat(listener.getFailedTests()).hasSize(1);
    ITestResult failedTestResult = listener.getFailedTests().get(0);
    assertThat(failedTestResult.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
    assertThat(failedTestResult.getAttribute(HOOK_METHOD_INVOKED_ATTRIBUTE)).isNull();
  }

  @Test
  public void hookFailureWithStatusAltered() {
    TestNG tng = create(HookFailureWithStatusAlteredSample.class);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedMethodNames()).hasSize(1);
    Consumer<List<ITestResult>> verifier =
        list -> {
          SoftAssertions assertions = new SoftAssertions();
          list.forEach(
              each -> {
                assertions.assertThat(each.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
                assertions.assertThat(each.getAttribute(HOOK_METHOD_INVOKED_ATTRIBUTE)).isNull();
              });
          assertions.assertAll();
        };
    verifier.accept(listener.getPassed());
    verifier.accept(listener.getInvoked());
  }

  @Test(dataProvider = "getConfigClasses")
  public void configurableSuccess(Class<?> clazz, String flow) {
    Reporter.log("Running scenario " + flow, true);
    TestNG tng = create(clazz);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedConfigs()).hasSize(4);
    assertThat(listener.getPassedConfigNames()).contains("bs", "bt", "bc", "bm");
    SoftAssertions assertions = new SoftAssertions();
    listener
        .getPassedConfigs()
        .forEach(
            each -> {
              assertions.assertThat(each.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
              Object[] parameters = (Object[]) each.getAttribute(HOOK_METHOD_PARAMS_ATTRIBUTE);
              if (parameters != null && parameters.length != 0) {
                assertions.assertThat(parameters).hasSize(1);
                assertions.assertThat(parameters[0]).isInstanceOf(Method.class);
                String methodName = ((Method) parameters[0]).getName();
                assertions.assertThat(methodName).isEqualTo("hookWasRun");
              }
            });
    assertions.assertAll();
  }

  @DataProvider(name = "getConfigClasses")
  public Object[][] getConfigClasses() {
    return new Object[][] {
      {ConfigurableSuccessSample.class, "IConfigurable as test class"},
      {ConfigurableSuccessWithListenerSample.class, "IConfigurable as listener"},
    };
  }

  @Test
  public void configurableFailure() {
    TestNG tng = create(ConfigurableFailureSample.class);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedConfigNames()).isEmpty();
    assertThat(listener.getFailedConfigs()).hasSize(1);
    ITestResult failedConfigResult = listener.getFailedConfigs().get(0);
    assertThat(failedConfigResult.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
    assertThat(failedConfigResult.getAttribute(HOOK_METHOD_INVOKED_ATTRIBUTE)).isNull();
    assertThat(listener.getSkippedConfigs()).hasSize(3);
    SoftAssertions assertions = new SoftAssertions();
    listener
        .getSkippedConfigs()
        .forEach(
            each -> {
              assertions.assertThat(each.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNull();
              assertions.assertThat(each.getAttribute(HOOK_METHOD_INVOKED_ATTRIBUTE)).isNull();
            });
    assertions.assertAll();
  }

  @Test
  public void configurableFailureWithStatusAltered() {
    TestNG tng = create(ConfigurableFailureWithStatusAlteredSample.class);
    TestResultsCollector listener = new TestResultsCollector();
    tng.addListener(listener);
    tng.run();
    assertThat(listener.getPassedConfigNames()).containsExactly("bs", "bt", "bc", "bm");
    assertThat(listener.getPassedConfigs()).hasSize(4);
    SoftAssertions assertions = new SoftAssertions();
    listener
        .getPassedConfigs()
        .forEach(
            each -> {
              assertions.assertThat(each.getAttribute(HOOK_INVOKED_ATTRIBUTE)).isNotNull();
              assertions.assertThat(each.getAttribute(HOOK_METHOD_INVOKED_ATTRIBUTE)).isNull();
            });
    assertions.assertAll();
  }

  @Test(description = "GITHUB-2818", dataProvider = "callback")
  public void tesFailuresFromCallbackInvocationSkipsCanBeDisabledViaJVMArgs(
      Class<?> cls, int expected) {
    try {
      System.setProperty(RuntimeBehavior.IGNORE_CALLBACK_INVOCATION_SKIPS, "true");
      TestNG testng = create(cls);
      testng.run();
      int status = testng.getStatus();
      assertThat(status).isEqualTo(expected);
    } finally {
      System.setProperty(RuntimeBehavior.IGNORE_CALLBACK_INVOCATION_SKIPS, "");
    }
  }

  @DataProvider(name = "callback")
  public Object[][] getCallBackClasses() {
    return new Object[][] {
      {CallBackSample.ConfigCallBackSkipTestCase.class, 0},
      {CallBackSample.TestCallBackSkipTestCase.class, 1},
    };
  }

  @Test(description = "GITHUB-3788", dataProvider = "parallelModes")
  public void aTestWithATimeOutFailsWhenTheHookableDoesNotCallIt(XmlSuite.ParallelMode parallel) {
    TestNG testng = create(test.hook.issue3788.TestClassSample.class);
    testng.setParallel(parallel);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests())
        .extracting(result -> result.getMethod().getMethodName())
        .containsExactlyInAnyOrder("withTimeOut", "withoutTimeOut");
    assertThat(listener.getFailedTests())
        .extracting(ITestResult::getThrowable)
        .hasOnlyElementsOfType(TestNotInvokedException.class);
  }

  @DataProvider(name = "parallelModes")
  public Object[][] parallelModes() {
    return new Object[][] {{XmlSuite.ParallelMode.NONE}, {XmlSuite.ParallelMode.METHODS}};
  }

  @DataProvider
  public Object[][] inheritedHookModes() {
    List<Object[]> modes = new ArrayList<>();
    for (XmlSuite.ParallelMode parallel :
        new XmlSuite.ParallelMode[] {XmlSuite.ParallelMode.NONE, XmlSuite.ParallelMode.METHODS}) {
      for (boolean timed : new boolean[] {false, true}) {
        for (boolean global : new boolean[] {false, true}) {
          modes.add(new Object[] {parallel, timed, global});
        }
      }
    }
    return modes.toArray(new Object[0][]);
  }

  @Test(dataProvider = "inheritedHookModes", description = "GITHUB-3893")
  public void inheritedMethodsUseTheInstanceHooks(
      XmlSuite.ParallelMode parallel, boolean timed, boolean global) {
    assertInheritedHookCalls(InheritedHookSample.Hooked.class, parallel, timed, global, "instance");
  }

  @Test(dataProvider = "inheritedHookModes", description = "GITHUB-3893")
  public void classesWithoutHooksKeepNormalInvocationAndGlobalFallback(
      XmlSuite.ParallelMode parallel, boolean timed, boolean global) {
    assertInheritedHookCalls(
        InheritedHookSample.Plain.class, parallel, timed, global, global ? "global" : "");
  }

  private void assertInheritedHookCalls(
      Class<?> sample,
      XmlSuite.ParallelMode parallel,
      boolean timed,
      boolean global,
      String source) {
    XmlSuite suite = createXmlSuite("inherited-hooks");
    suite.setParallel(parallel);
    XmlTest test = createXmlTest(suite, "hooks", sample);
    test.setTimeOut(timed ? 10000L : 0L);
    TestNG testng = create(suite);
    if (global) {
      testng.addListener(new InheritedHookSample.GlobalHooks());
    }
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests()).isEmpty();
    assertThat(listener.getConfigurationFailures()).isEmpty();
    assertThat(listener.getConfigurationSkips()).isEmpty();
    assertThat(listener.getPassedTests())
        .extracting(result -> result.getMethod().getMethodName())
        .containsExactlyInAnyOrder("inheritedTest", "ownTest");
    assertThat(listener.getTestContexts().get(0).getPassedConfigurations().getAllResults())
        .extracting(result -> result.getMethod().getMethodName())
        .containsExactlyInAnyOrder("inheritedSetUp", "ownSetUp", "inheritedSetUp", "ownSetUp");
    InheritedHookSample.Base instance =
        (InheritedHookSample.Base) listener.getPassedTests().get(0).getInstance();
    assertThat(listener.getPassedTests())
        .allSatisfy(result -> assertThat(result.getInstance()).isSameAs(instance));
    List<String> expected =
        new ArrayList<>(
            List.of(
                "body:inheritedSetUp",
                "body:ownSetUp",
                "body:inheritedTest",
                "body:inheritedSetUp",
                "body:ownSetUp",
                "body:ownTest"));
    if (!source.isEmpty()) {
      for (String method : new String[] {"inheritedTest", "ownTest"}) {
        expected.add(source + ":test:" + method);
        expected.add(source + ":test:" + method + ":returned");
        for (String config : new String[] {"inheritedSetUp", "ownSetUp"}) {
          expected.add(source + ":configuration:" + config);
          expected.add(source + ":configuration:" + config + ":returned");
        }
      }
    }
    assertThat(instance.getCalls()).containsExactlyInAnyOrderElementsOf(expected);
  }

  @DataProvider
  public Object[][] configurationTimeoutModes() {
    List<Object[]> modes = new ArrayList<>();
    for (XmlSuite.ParallelMode parallel :
        new XmlSuite.ParallelMode[] {XmlSuite.ParallelMode.NONE, XmlSuite.ParallelMode.METHODS}) {
      for (String mode :
          new String[] {
            "success",
            "timeout",
            "failure",
            "retry",
            "timeout-retry",
            "caused-failure",
            "external-interrupt"
          }) {
        modes.add(new Object[] {parallel, mode});
      }
    }
    return modes.toArray(new Object[0][]);
  }

  @Test(dataProvider = "configurationTimeoutModes", description = "GITHUB-3893")
  public void inheritedConfigurationCallbacksKeepExplicitTimeouts(
      XmlSuite.ParallelMode parallel, String mode) throws InterruptedException {
    assertExplicitConfigurationTimeout(parallel, mode, TimedConfigurableSample.Hooked.class, false);
  }

  @Test(dataProvider = "configurationTimeoutModes", description = "GITHUB-3893")
  public void globalConfigurationCallbacksKeepExplicitTimeouts(
      XmlSuite.ParallelMode parallel, String mode) throws InterruptedException {
    assertExplicitConfigurationTimeout(parallel, mode, TimedConfigurableSample.Plain.class, true);
  }

  @DataProvider
  public Object[][] ordinaryConfigurationTimeoutModes() {
    return java.util.Arrays.stream(configurationTimeoutModes())
        .filter(
            row ->
                !((String) row[1]).endsWith("retry")
                    && !row[1].equals("caused-failure")
                    && !row[1].equals("external-interrupt"))
        .toArray(Object[][]::new);
  }

  @Test(dataProvider = "ordinaryConfigurationTimeoutModes", description = "GITHUB-3893")
  public void ordinaryConfigurationsKeepExplicitTimeouts(
      XmlSuite.ParallelMode parallel, String mode) throws InterruptedException {
    assertExplicitConfigurationTimeout(parallel, mode, TimedConfigurableSample.Plain.class, false);
  }

  private void assertExplicitConfigurationTimeout(
      XmlSuite.ParallelMode parallel, String mode, Class<?> sample, boolean global)
      throws InterruptedException {
    XmlSuite suite = createXmlSuite("configuration-timeout");
    suite.setParallel(parallel);
    XmlTest test = createXmlTest(suite, "timed-config", sample);
    test.addParameter("mode", mode);
    TestNG testng = create(suite);
    if (global) {
      testng.addListener(new TimedConfigurableSample.Hooked());
    }
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    boolean failed =
        mode.equals("timeout") || mode.endsWith("failure") || mode.equals("external-interrupt");
    assertThat(listener.getConfigurationFailures()).hasSize(failed ? 1 : 0);
    assertThat(listener.getPassedTests()).hasSize(failed ? 0 : 1);
    assertThat(listener.getSkippedTests()).hasSize(failed ? 1 : 0);
    ITestResult result =
        failed ? listener.getConfigurationFailures().get(0) : listener.getPassedTests().get(0);
    TimedConfigurableSample.Base instance = (TimedConfigurableSample.Base) result.getInstance();
    assertThat(instance.finished.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
    for (Thread worker : instance.workers) {
      if (!worker.equals(Thread.currentThread())) {
        worker.join(5000);
        assertThat(worker.isAlive()).isFalse();
      }
    }
    assertThat(instance.hooks.get())
        .isEqualTo(global || sample == TimedConfigurableSample.Hooked.class ? 1 : 0);
    assertThat(instance.bodies.get()).isEqualTo(mode.endsWith("retry") ? 2 : 1);
    assertThat(instance.tests.get()).isEqualTo(failed ? 0 : 1);
    if (mode.equals("external-interrupt")) {
      assertThat(instance.externalInterruptPreserved).isTrue();
      assertThat(result.getThrowable()).isInstanceOf(InterruptedException.class);
    } else if (mode.equals("timeout")) {
      assertThat(result.getThrowable())
          .isInstanceOfAny(
              org.testng.internal.thread.ThreadTimeoutException.class, InterruptedException.class);
    } else if (mode.endsWith("failure")) {
      Throwable failure = result.getThrowable();
      if (!global
          && sample.equals(TimedConfigurableSample.Plain.class)
          && failure.getCause() != null) {
        failure = failure.getCause();
      }
      assertThat(failure)
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("configuration failed");
    }
  }

  public static class TestResultsCollector implements IInvokedMethodListener {
    private final List<ITestResult> passed = new ArrayList<>();
    private final List<ITestResult> invoked = new ArrayList<>();
    private final List<ITestResult> passedConfigs = new ArrayList<>();

    @Override
    public void afterInvocation(IInvokedMethod method, ITestResult testResult) {
      invoked.add(testResult);
      if (testResult.isSuccess()) {
        if (method.isTestMethod()) {
          passed.add(testResult);
        }
        if (method.isConfigurationMethod()) {
          passedConfigs.add(testResult);
        }
      }
    }

    public List<ITestResult> getPassedConfigs() {
      return passedConfigs;
    }

    public List<ITestResult> getFailedConfigs() {
      return invoked.stream()
          .filter(each -> each.getStatus() == ITestResult.FAILURE)
          .collect(Collectors.toList());
    }

    public List<ITestResult> getSkippedConfigs() {
      return invoked.stream()
          .filter(each -> !each.getMethod().isTest())
          .filter(each -> each.getStatus() == ITestResult.SKIP)
          .collect(Collectors.toList());
    }

    public List<ITestResult> getPassed() {
      return passed;
    }

    public List<ITestResult> getInvoked() {
      return invoked;
    }

    public List<ITestResult> getFailedTests() {
      return invoked.stream()
          .filter(each -> each.getMethod().isTest())
          .filter(each -> each.getStatus() == ITestResult.FAILURE)
          .collect(Collectors.toList());
    }

    public List<String> getPassedMethodNames() {
      return asString(passed);
    }

    public List<String> getPassedConfigNames() {
      return asString(passedConfigs);
    }

    private static List<String> asString(List<ITestResult> list) {
      return list.stream()
          .map(each -> each.getMethod().getMethodName())
          .collect(Collectors.toList());
    }
  }
}
