package org.testng.listeners;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.testng.IMethodInstance;
import org.testng.IMethodInterceptor;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGListener;
import org.testng.ITestResult;
import org.testng.ListenerComparator;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.reporters.ParameterSnapshotReader;
import org.testng.internal.reporters.ParameterSnapshots;
import org.testng.listeners.samples.issue4034.FailingConfigurationSample;
import org.testng.listeners.samples.issue4034.FailingSample;
import org.testng.listeners.samples.issue4034.LateListenersSample;
import org.testng.listeners.samples.issue4034.PlainSample;
import org.testng.listeners.samples.issue4034.Recorder;
import org.testng.listeners.samples.issue4034.TwoMethodsSample;
import org.testng.listeners.samples.issue4034.com.intellij.rt.IdeListener;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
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

  private static final List<String> FAILURE_EVENTS =
      List.of(
          "onTestFailure",
          "onTestFailedButWithinSuccessPercentage",
          "onTestFailedWithTimeout",
          "onTestSkipped",
          "onConfigurationFailure",
          "onConfigurationSkip");

  /** TestNG calls the listeners in the same order for all these events. */
  private static final List<String> SAME_ORDER_EVENTS =
      List.of(
          "onBeforeClass",
          "onAfterClass",
          "intercept(methods)",
          "intercept(rows)",
          "beforeDataProviderExecution",
          "afterDataProviderExecution");

  @DataProvider
  public Object[][] comparators() {
    ListenerComparator reversedNames = (left, right) -> nameOf(right).compareTo(nameOf(left));
    // It finds all the listeners of this test equal.
    ListenerComparator reportersLast =
        (left, right) -> Boolean.compare(left instanceof IReporter, right instanceof IReporter);
    return new Object[][] {
      // Without a comparator, TestNG gives no order to two data provider listeners or class
      // listeners.
      {null, List.of("first", "a", "last")},
      {reportersLast, List.of("first", "a", "last")},
      {reversedNames, List.of("last", "first", "b", "a")},
    };
  }

  @Test(dataProvider = "comparators")
  public void theComparatorComesBeforeTheOrderOfAListener(
      ListenerComparator comparator, List<String> expected) {
    List<Recorder> listeners = new ArrayList<>(List.of(new Last(), new Recorder("a") {}));
    if (expected.contains("b")) {
      listeners.add(new Recorder("b") {});
    }
    listeners.add(new First());

    Map<String, List<String>> calls = run(comparator, listeners, PlainSample.class);

    Map<String, List<String>> expectedCalls = new TreeMap<>();
    START_EVENTS.forEach(event -> expectedCalls.put(event, expected));
    SAME_ORDER_EVENTS.forEach(event -> expectedCalls.put(event, expected));
    END_EVENTS.forEach(event -> expectedCalls.put(event, reversed(expected)));
    assertThat(calls).containsExactlyInAnyOrderEntriesOf(expectedCalls);
  }

  @Test
  public void theOrderAppliesToFailuresAndSkips() {
    List<Recorder> listeners = List.of(new Last(), new Recorder("a") {}, new First());

    Map<String, List<String>> calls =
        run(null, listeners, FailingSample.class, FailingConfigurationSample.class);

    assertThat(calls).containsKeys(FAILURE_EVENTS.toArray(new String[0]));
    for (String event : FAILURE_EVENTS) {
      List<String> names = calls.get(event);
      for (int i = 0; i < names.size(); i += 3) {
        assertThat(names.subList(i, i + 3)).as(event).containsExactly("last", "a", "first");
      }
    }
  }

  @Test
  public void theListenerOfAnIdeStaysLast() {
    List<Recorder> listeners = List.of(new IdeListener(), new Last(), new First());

    Map<String, List<String>> calls = run(null, listeners, PlainSample.class);

    Map<String, List<String>> expectedCalls = new TreeMap<>();
    START_EVENTS.forEach(event -> expectedCalls.put(event, List.of("first", "last", "ide")));
    END_EVENTS.forEach(event -> expectedCalls.put(event, List.of("last", "first", "ide")));
    // These events do not know the listeners of an IDE.
    SAME_ORDER_EVENTS.forEach(event -> expectedCalls.put(event, List.of("ide", "first", "last")));
    assertThat(calls).containsExactlyInAnyOrderEntriesOf(expectedCalls);
  }

  /** The run has started when TestNG reads the annotation, so it calls each listener at once. */
  @Test
  public void aListenerThatTestNGFindsLateStartsAtOnce() {
    LateListenersSample.CALLS.clear();

    create(LateListenersSample.class).run();

    assertThat(LateListenersSample.CALLS)
        .containsExactly("start last", "start first", "finish last", "finish first");
  }

  @DataProvider
  public Object[][] interceptors() {
    return new Object[][] {
      {0, List.of("two", "one")},
      // The interceptor of TestNG runs after this one, and applies preserve-order again.
      {-1, List.of("one", "two")},
    };
  }

  @Test(dataProvider = "interceptors")
  public void aNegativeOrderPutsAnInterceptorBeforePreserveOrder(int order, List<String> expected) {
    XmlTest test = createXmlTest(createXmlSuite("suite"), "test");
    XmlClass xmlClass = new XmlClass(TwoMethodsSample.class);
    xmlClass.setIncludedMethods(List.of(new XmlInclude("one", 0), new XmlInclude("two", 1)));
    test.getXmlClasses().add(xmlClass);
    TestNG testng = create(test.getSuite());
    testng.addListener(new Reverser(order));
    List<String> methods = new ArrayList<>();
    testng.addListener(
        new ITestListener() {
          @Override
          public void onTestStart(ITestResult result) {
            methods.add(result.getName());
          }
        });

    testng.run();

    assertThat(methods).isEqualTo(expected);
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
        ? ((Recorder) listener).name()
        : listener.getClass().getName();
  }

  private static List<String> reversed(List<String> names) {
    List<String> result = new ArrayList<>(names);
    Collections.reverse(result);
    return result;
  }

  private static Map<String, List<String>> run(
      ListenerComparator comparator, List<Recorder> listeners, Class<?>... samples) {
    Map<String, List<String>> calls = new TreeMap<>();
    TestNG testng = create(samples);
    testng.setUseDefaultListeners(false);
    if (comparator != null) {
      testng.setListenerComparator(comparator);
    }
    for (Recorder listener : listeners) {
      listener.recordTo(calls);
      testng.addListener(listener);
    }
    testng.run();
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

  private static class Reverser implements IMethodInterceptor {
    private final int order;

    Reverser(int order) {
      this.order = order;
    }

    @Override
    public int listenerOrder() {
      return order;
    }

    @Override
    public List<IMethodInstance> intercept(List<IMethodInstance> methods, ITestContext context) {
      List<IMethodInstance> result = new ArrayList<>(methods);
      Collections.reverse(result);
      return result;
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
}
