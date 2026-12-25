package org.testng;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.internal.Configuration;
import org.testng.internal.IConfiguration;
import org.testng.internal.MethodSorting;
import org.testng.internal.objects.DefaultTestObjectFactory;
import org.testng.internal.result.TestResult;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class TestRunnerTest {
  @Test
  public void listenersShouldBeAppliedInDeclarationOrder_one() {
    TestRunner testRunner = createTestRunner(TestWithOneListener.class);

    List<IConfigurationListener> configurationListeners = testRunner.getConfigurationListeners();

    assertThat(classesOf(configurationListeners, 1)).containsExactly(FooListener.class);
  }

  @Test
  public void listenersShouldBeAppliedInDeclarationOrder_two() {
    TestRunner testRunner = createTestRunner(TestWithTwoListeners.class);

    List<IConfigurationListener> configurationListeners = testRunner.getConfigurationListeners();

    assertThat(classesOf(configurationListeners, 2))
        .containsExactly(FooListener.class, BarListener.class);
  }

  @Test
  public void listenersShouldBeAppliedInDeclarationOrder_three() {
    TestRunner testRunner = createTestRunner(TestWithThreeListeners.class);

    List<IConfigurationListener> configurationListeners = testRunner.getConfigurationListeners();

    assertThat(classesOf(configurationListeners, 3))
        .containsExactly(FooListener.class, BarListener.class, ZooListener.class);
  }

  @Listeners(FooListener.class)
  public static class TestWithOneListener {
    @Test
    public void some() {}
  }

  @Listeners({FooListener.class, BarListener.class})
  public static class TestWithTwoListeners {
    @BeforeMethod
    public void setup() {}

    @Test
    public void some() {}
  }

  @Listeners({FooListener.class, BarListener.class, ZooListener.class})
  public static class TestWithThreeListeners {
    @Test
    public void some() {}
  }

  public static class FooListener implements IConfigurationListener {}

  public static class BarListener implements IConfigurationListener {}

  public static class ZooListener implements IConfigurationListener {}

  /**
   * A test context reports when it started from the moment it exists, and reports no end until it
   * has run. Nothing covered either, and both are published through ITestContext.
   */
  @Test
  public void aTestContextReportsWhenItStartedAndNotYetWhenItEnded() {
    TestRunner runner = createTestRunner(TestWithOneListener.class);

    assertThat(runner.getStartInstant()).isNotNull();
    assertThat(runner.getEndInstant()).isNull();
  }

  /**
   * The deprecated pair still has to answer the same moment as the one that replaced it, to the
   * millisecond it has always been published with. Deprecated itself, which is how a test of
   * deprecated API says so rather than suppressing the warning it earns.
   */
  @Deprecated
  @Test
  public void theDeprecatedDatePairAgreesWithTheInstantPair() {
    TestRunner runner = createTestRunner(TestWithOneListener.class);

    assertThat(runner.getStartDate()).isEqualTo(Date.from(runner.getStartInstant()));
  }

  /** The answer is a copy, so a caller that writes to it cannot move the runner. */
  @Deprecated
  @SuppressWarnings("JavaUtilDate") // writing to a Date is the claim under test, not an oversight
  @Test
  public void theDeprecatedStartDateIsACopy() {
    TestRunner runner = createTestRunner(TestWithOneListener.class);

    Date first = runner.getStartDate();
    first.setTime(0);

    assertThat(runner.getStartDate()).isNotEqualTo(first);
  }

  /**
   * A pooled invocation counts its failure, then the time-out of its pool reports it before its
   * result arrives. The replacement does not count the failure again, and the late result adds
   * nothing. TestInvoker counts in the same way. See GITHUB-3809.
   */
  @Test(description = "GITHUB-3809")
  public void aFailureCountedBeforeTheTakeOverCountsOnce() {
    TestRunner runner = createTestRunner(TestWithOneListener.class);
    ITestNGMethod invocation = runner.getAllTestMethods()[0];
    AtomicInteger failures = new AtomicInteger();
    runner.markInvocationStarted(invocation);

    boolean counted = runner.countPooledFailure(invocation, failures::incrementAndGet);
    TestResult replacement = failureOf(invocation, runner);
    boolean takenOver =
        runner.takeOverInvocation(
            invocation,
            replacement,
            () -> {
              if (!runner.hasCountedPooledFailure(invocation)) {
                failures.incrementAndGet();
              }
            },
            emptyList(),
            emptyList());
    boolean lateAdmitted =
        runner.notifyTestListenersIfNotFrozen(
            invocation, failureOf(invocation, runner), emptyList(), emptyList());

    assertThat(counted).isTrue();
    assertThat(takenOver).isTrue();
    assertThat(lateAdmitted).isFalse();
    assertThat(failures).hasValue(1);
    assertThat(runner.getFailedTests().getAllResults()).containsExactly(replacement);
  }

  /** The time-out of the pool reports the invocation first: its late failure does not count. */
  @Test(description = "GITHUB-3809")
  public void aFailureAfterTheTakeOverDoesNotCount() {
    TestRunner runner = createTestRunner(TestWithOneListener.class);
    ITestNGMethod invocation = runner.getAllTestMethods()[0];
    AtomicInteger failures = new AtomicInteger();
    runner.markInvocationStarted(invocation);

    TestResult replacement = failureOf(invocation, runner);
    runner.takeOverInvocation(
        invocation, replacement, failures::incrementAndGet, emptyList(), emptyList());
    boolean counted = runner.countPooledFailure(invocation, failures::incrementAndGet);

    assertThat(counted).isFalse();
    assertThat(failures).hasValue(1);
    assertThat(runner.getFailedTests().getAllResults()).containsExactly(replacement);
  }

  private static TestResult failureOf(ITestNGMethod method, ITestContext context) {
    TestResult result =
        TestResult.newEndTimeAwareTestResult(
            method, context, new AssertionError("failed"), System.currentTimeMillis());
    result.setStatus(ITestResult.FAILURE);
    return result;
  }

  private <T> List<Class<?>> classesOf(List<T> values, int limit) {
    return values.stream().limit(limit).map(Object::getClass).collect(Collectors.toList());
  }

  private TestRunner createTestRunner(Class<?> testClass) {
    IConfiguration configuration = new Configuration();
    configuration.setObjectFactory(new DefaultTestObjectFactory());
    XmlSuite xmlSuite = new XmlSuite();
    XmlTest xmlTest = new XmlTest(xmlSuite);
    xmlSuite.addTest(xmlTest);
    XmlClass xmlClass = new XmlClass(testClass.getName());
    xmlTest.getXmlClasses().add(xmlClass);
    String outputDir = "build/reports/tests/test";
    // The SuiteRunner handed to newTestRunner is its own ISuiteRunnerListener, as in production.
    ITestRunnerFactory factory =
        (suite, test, listeners, classListeners) ->
            new TestRunner(
                configuration,
                suite,
                test,
                false,
                listeners,
                classListeners,
                (ISuiteRunnerListener) suite);
    @SuppressWarnings("removal")
    SuiteRunner suite =
        new SuiteRunner(configuration, xmlSuite, outputDir, factory, MethodSorting.NONE);
    return factory.newTestRunner(suite, xmlTest, emptyList(), emptyList());
  }
}
