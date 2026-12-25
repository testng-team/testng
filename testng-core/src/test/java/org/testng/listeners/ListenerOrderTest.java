package org.testng.listeners;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.testng.IClassListener;
import org.testng.IConfigurationListener;
import org.testng.IDataProviderListener;
import org.testng.IDataProviderMethod;
import org.testng.IExecutionListener;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ISuiteResult;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.ListenerComparator;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.reporters.ParameterSnapshotReader;
import org.testng.internal.reporters.ParameterSnapshots;
import org.testng.listeners.samples.issue4034.PlainSample;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

/** GITHUB-4034. A listener asks for its place with {@link ITestNGListener#listenerOrder()}. */
public class ListenerOrderTest extends SimpleBaseTest {

  private static final List<String> START_EVENTS =
      List.of(
          "onExecutionStart",
          "onStart(ISuite)",
          "onStart(ITestContext)",
          "beforeConfiguration",
          "beforeInvocation(configuration)",
          "onTestStart",
          "beforeInvocation(test)");

  private static final List<String> END_EVENTS =
      List.of(
          "onExecutionFinish",
          "onFinish(ISuite)",
          "onFinish(ITestContext)",
          "onConfigurationSuccess",
          "afterInvocation(configuration)",
          "onTestSuccess",
          "afterInvocation(test)");

  /** TestNG does not reverse the listeners for the end of these events. */
  private static final List<String> SAME_ORDER_EVENTS =
      List.of(
          "onBeforeClass",
          "onAfterClass",
          "beforeDataProviderExecution",
          "afterDataProviderExecution");

  @DataProvider
  public Object[][] comparators() {
    ListenerComparator reversedNames = (left, right) -> nameOf(right).compareTo(nameOf(left));
    return new Object[][] {
      // Without a comparator, TestNG gives no order to two data provider listeners or class
      // listeners.
      {null, List.of("first", "a", "last")},
      {reversedNames, List.of("first", "b", "a", "last")},
    };
  }

  @Test(dataProvider = "comparators")
  public void theOrderOfAListenerComesBeforeTheComparator(
      ListenerComparator comparator, List<String> expected) {
    List<Recorder> listeners = new ArrayList<>(List.of(new Last(), new Recorder("a") {}));
    if (expected.contains("b")) {
      listeners.add(new Recorder("b") {});
    }
    listeners.add(new First());

    Map<String, List<String>> calls = run(comparator, listeners);

    List<String> reversed = new ArrayList<>(expected);
    Collections.reverse(reversed);
    Map<String, List<String>> expectedCalls = new TreeMap<>();
    START_EVENTS.forEach(event -> expectedCalls.put(event, expected));
    SAME_ORDER_EVENTS.forEach(event -> expectedCalls.put(event, expected));
    END_EVENTS.forEach(event -> expectedCalls.put(event, reversed));
    assertThat(calls).containsExactlyInAnyOrderEntriesOf(expectedCalls);
  }

  @DataProvider
  public Object[][] maskers() {
    ListenerComparator maskerFirst =
        (left, right) -> Boolean.compare(right instanceof Masker, left instanceof Masker);
    return new Object[][] {{null, -1}, {maskerFirst, 0}};
  }

  /**
   * TestNG stores the parameters for the reports when a test starts. A listener that comes before
   * this can hide a value from the reports.
   */
  @Test(dataProvider = "maskers")
  public void aListenerThatComesFirstChangesTheReportedParameters(
      ListenerComparator comparator, int order) {
    TestNG testng = create(PlainSample.class);
    testng.setUseDefaultListeners(false);
    if (comparator != null) {
      testng.setListenerComparator(comparator);
    }
    List<String> reported = new ArrayList<>();
    ParameterSnapshotReader reporter =
        new ParameterSnapshotReader() {
          @Override
          public void generateReport(
              List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
            for (ISuiteResult result : suites.get(0).getResults().values()) {
              for (ITestResult test : result.getTestContext().getPassedTests().getAllResults()) {
                reported.addAll(ParameterSnapshots.reportedPlainValuesOf(test));
              }
            }
          }
        };
    testng.addListener(reporter);
    testng.addListener(new Masker(order));

    testng.run();

    assertThat(reported).containsExactly("masked");
  }

  /** META-INF/services of the test resources also registers listeners. */
  private static String nameOf(ITestNGListener listener) {
    return listener instanceof Recorder
        ? ((Recorder) listener).name
        : listener.getClass().getName();
  }

  private static Map<String, List<String>> run(
      ListenerComparator comparator, List<Recorder> listeners) {
    Map<String, List<String>> calls = new TreeMap<>();
    TestNG testng = create(PlainSample.class);
    testng.setUseDefaultListeners(false);
    if (comparator != null) {
      testng.setListenerComparator(comparator);
    }
    for (Recorder listener : listeners) {
      listener.calls = calls;
      testng.addListener(listener);
    }
    testng.run();
    assertThat(testng.getStatus()).isZero();
    return calls;
  }

  private static class Masker implements ITestListener {
    private final int order;

    Masker(int order) {
      this.order = order;
    }

    @Override
    public int listenerOrder() {
      return order;
    }

    @Override
    public void onTestStart(ITestResult result) {
      result.setParameters(new Object[] {"masked"});
    }
  }

  private static class First extends Recorder {
    First() {
      super("first");
    }

    @Override
    public int listenerOrder() {
      return -1;
    }
  }

  private static class Last extends Recorder {
    Last() {
      super("last");
    }

    @Override
    public int listenerOrder() {
      return 1;
    }
  }

  /** Abstract, because TestNG keeps one listener of each class. */
  private abstract static class Recorder
      implements IExecutionListener,
          ISuiteListener,
          ITestListener,
          IClassListener,
          IConfigurationListener,
          IDataProviderListener,
          IInvokedMethodListener {

    private final String name;
    private Map<String, List<String>> calls;

    Recorder(String name) {
      this.name = name;
    }

    private void record(String event) {
      calls.computeIfAbsent(event, key -> new ArrayList<>()).add(name);
    }

    private static String kind(IInvokedMethod method) {
      return method.isTestMethod() ? "(test)" : "(configuration)";
    }

    @Override
    public void onExecutionStart() {
      record("onExecutionStart");
    }

    @Override
    public void onExecutionFinish() {
      record("onExecutionFinish");
    }

    @Override
    public void onStart(ISuite suite) {
      record("onStart(ISuite)");
    }

    @Override
    public void onFinish(ISuite suite) {
      record("onFinish(ISuite)");
    }

    @Override
    public void onStart(ITestContext context) {
      record("onStart(ITestContext)");
    }

    @Override
    public void onFinish(ITestContext context) {
      record("onFinish(ITestContext)");
    }

    @Override
    public void onBeforeClass(ITestClass testClass) {
      record("onBeforeClass");
    }

    @Override
    public void onAfterClass(ITestClass testClass) {
      record("onAfterClass");
    }

    @Override
    public void beforeConfiguration(ITestResult result) {
      record("beforeConfiguration");
    }

    @Override
    public void onConfigurationSuccess(ITestResult result) {
      record("onConfigurationSuccess");
    }

    @Override
    public void beforeDataProviderExecution(
        IDataProviderMethod dataProvider, ITestNGMethod method, ITestContext context) {
      record("beforeDataProviderExecution");
    }

    @Override
    public void afterDataProviderExecution(
        IDataProviderMethod dataProvider, ITestNGMethod method, ITestContext context) {
      record("afterDataProviderExecution");
    }

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult result) {
      record("beforeInvocation" + kind(method));
    }

    @Override
    public void afterInvocation(IInvokedMethod method, ITestResult result) {
      record("afterInvocation" + kind(method));
    }

    @Override
    public void onTestStart(ITestResult result) {
      record("onTestStart");
    }

    @Override
    public void onTestSuccess(ITestResult result) {
      record("onTestSuccess");
    }
  }
}
