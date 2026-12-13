package org.testng.invocationcount.issue3785;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.invocationcount.samples.issue3785.InvocationDateSample.waitForTheNextMillisecond;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.testng.IConfigurationListener;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.invocationcount.samples.issue3785.InvocationDateSample.DataDriven;
import org.testng.invocationcount.samples.issue3785.InvocationDateSample.DependsOnAFailure;
import org.testng.invocationcount.samples.issue3785.InvocationDateSample.OneCall;
import org.testng.invocationcount.samples.issue3785.InvocationDateSample.Repeated;
import org.testng.invocationcount.samples.issue3785.InvocationDateSample.RepeatedInAPool;
import org.testng.invocationcount.samples.issue3785.InvocationDateSample.SetUpFailsOnTheSecondCall;
import org.testng.listeners.samples.testng1232.TestListenerFor1232;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  @DataProvider(name = "withAnInvokedMethodListener")
  public Object[][] withAnInvokedMethodListener() {
    return new Object[][] {
      {Repeated.class, true},
      {DataDriven.class, true},
      {SetUpFailsOnTheSecondCall.class, true},
      // The calls can share a date, so this row can pass without the fix too.
      {RepeatedInAPool.class, false},
    };
  }

  @DataProvider(name = "withoutAnInvokedMethodListener")
  public Object[][] withoutAnInvokedMethodListener() {
    return new Object[][] {
      {Repeated.class, 3},
      {DataDriven.class, 3},
      {SetUpFailsOnTheSecondCall.class, 3},
      // Each method runs once, so this row passes without the fix too.
      {OneCall.class, 1},
    };
  }

  @Test(dataProvider = "withAnInvokedMethodListener", description = "GITHUB-3785")
  public void eachInvokedMethodHasTheDateThatTheListenersGotForItsCall(
      Class<?> sample, boolean callsOneAfterTheOther) {
    CallsSeenByListeners listener = new CallsSeenByListeners();
    InvokedMethodsOfTheSuite suite = new InvokedMethodsOfTheSuite();
    TestNG testng = create(sample);
    testng.addListener(listener);
    testng.addListener(suite);
    testng.run();

    Map<String, List<IInvokedMethod>> callsByMethod = byMethodName(listener.calls);
    assertThat(callsByMethod)
        .isNotEmpty()
        .allSatisfy((name, calls) -> assertThat(calls).hasSize(3));
    if (callsOneAfterTheOther) {
      // Without this, each call could have the date of the last call and the test would pass.
      assertThat(callsByMethod)
          .allSatisfy(
              (name, calls) ->
                  assertThat(calls.get(0).getDate()).isLessThan(calls.get(2).getDate()));
    }
    assertThatTheSuiteHasTheDatesOf(listener.calls, suite.invokedMethods);
  }

  @Test(description = "GITHUB-3785")
  public void aSkippedTestHasTheDateThatTheListenersGotForIt() {
    CallsSeenByListeners listener = new CallsSeenByListeners();
    InvokedMethodsOfTheSuite suite = new InvokedMethodsOfTheSuite();
    TestNG testng = create(DependsOnAFailure.class);
    testng.addListener(listener);
    testng.addListener(suite);
    testng.addListener(new SlowOnTestStart());
    testng.run();

    // TestNG starts the result of the skipped test before onTestStart, and gives the listeners a
    // date after onTestStart. So that date is not the start of the result.
    assertThat(listener.calls)
        .filteredOn(call -> call.getTestResult().getStatus() == ITestResult.SKIP)
        .singleElement()
        .satisfies(
            call ->
                assertThat(call.getDate()).isGreaterThan(call.getTestResult().getStartMillis()));
    assertThatTheSuiteHasTheDatesOf(listener.calls, suite.invokedMethods);
  }

  @Test(dataProvider = "withoutAnInvokedMethodListener", description = "GITHUB-3785")
  public void withoutAnInvokedMethodListenerEachDateFallsWithinItsOwnCall(
      Class<?> sample, int callsOfEachMethod) {
    InvokedMethodsOfTheSuite suite = new InvokedMethodsOfTheSuite();
    SlowBeforeConfiguration configurationListener = new SlowBeforeConfiguration();
    TestNG testng = create(sample);
    // The tests of testng-core load this invoked-method listener through ServiceLoader. Without
    // it, the run has no invoked-method listener, as in the report of GITHUB-3785.
    testng.setListenersToSkipFromBeingWiredInViaServiceLoaders(TestListenerFor1232.class.getName());
    testng.addListener(suite);
    testng.addListener(configurationListener);
    testng.run();

    Map<String, List<IInvokedMethod>> callsByMethod = byMethodName(suite.invokedMethods);
    assertThat(callsByMethod)
        .isNotEmpty()
        .allSatisfy((name, calls) -> assertThat(calls).hasSize(callsOfEachMethod));
    long first =
        suite.invokedMethods.stream()
            .mapToLong(m -> m.getTestResult().getStartMillis())
            .min()
            .orElseThrow();
    // The calls of one method run one after the other. So the date of a call is not earlier than
    // the end of the call before it, and not later than its own end. A configuration method runs
    // after its beforeConfiguration listeners return, so its date is not earlier than that either.
    List<String> outside = new ArrayList<>();
    callsByMethod.forEach(
        (name, calls) -> {
          List<IInvokedMethod> inOrder = new ArrayList<>(calls);
          inOrder.sort(
              Comparator.<IInvokedMethod>comparingLong(m -> m.getTestResult().getStartMillis())
                  .thenComparingLong(m -> m.getTestResult().getEndMillis()));
          long previousEnd = first;
          for (int i = 0; i < inOrder.size(); i++) {
            IInvokedMethod call = inOrder.get(i);
            ITestResult result = call.getTestResult();
            if (call.getDate() < previousEnd || call.getDate() > result.getEndMillis()) {
              outside.add(
                  String.format(
                      "%s, call %d: date +%d ms, previous call ends +%d ms, this call ends +%d ms",
                      name,
                      i + 1,
                      call.getDate() - first,
                      previousEnd - first,
                      result.getEndMillis() - first));
            }
            Long listenersReturned = configurationListener.returnedAt.get(result);
            if (listenersReturned != null
                && result.getStatus() != ITestResult.SKIP
                && call.getDate() < listenersReturned) {
              outside.add(
                  String.format(
                      "%s, call %d: date +%d ms, beforeConfiguration returned +%d ms",
                      name, i + 1, call.getDate() - first, listenersReturned - first));
            }
            previousEnd = result.getEndMillis();
          }
        });
    assertThat(outside).isEmpty();
  }

  /**
   * Checks that {@link ISuite#getAllInvokedMethods()} returns the results of {@code calls}, each
   * with the date that the invoked-method listeners got for it.
   */
  private static void assertThatTheSuiteHasTheDatesOf(
      List<IInvokedMethod> calls, List<IInvokedMethod> invokedMethods) {
    IdentityHashMap<ITestResult, Long> datesOfTheSuite = new IdentityHashMap<>();
    invokedMethods.forEach(m -> datesOfTheSuite.put(m.getTestResult(), m.getDate()));
    assertThat(datesOfTheSuite).hasSameSizeAs(calls);
    long first = calls.stream().mapToLong(IInvokedMethod::getDate).min().orElseThrow();
    List<String> expected =
        calls.stream().map(c -> describe(c.getTestResult(), c.getDate(), first)).collect(toList());
    List<String> actual =
        calls.stream()
            .map(c -> describe(c.getTestResult(), datesOfTheSuite.get(c.getTestResult()), first))
            .collect(toList());
    assertThat(actual).containsExactlyElementsOf(expected);
  }

  private static Map<String, List<IInvokedMethod>> byMethodName(List<IInvokedMethod> calls) {
    return calls.stream()
        .collect(groupingBy(m -> m.getTestMethod().getMethodName(), LinkedHashMap::new, toList()));
  }

  private static String describe(ITestResult result, Long date, long first) {
    String name = result.getMethod().getMethodName();
    return date == null ? name + " has no date" : name + " +" + (date - first) + " ms";
  }

  /** Keeps each call that the invoked-method listeners get, in the order they get it. */
  private static class CallsSeenByListeners implements IInvokedMethodListener {
    final List<IInvokedMethod> calls = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      calls.add(method);
    }
  }

  /** Keeps what {@link ISuite#getAllInvokedMethods()} returns when the suite ends. */
  private static class InvokedMethodsOfTheSuite implements ISuiteListener {
    List<IInvokedMethod> invokedMethods = Collections.emptyList();

    @Override
    public void onFinish(ISuite suite) {
      invokedMethods = suite.getAllInvokedMethods();
    }
  }

  /** Makes the clock move in onTestStart. */
  private static class SlowOnTestStart implements ITestListener {
    @Override
    public void onTestStart(ITestResult result) {
      waitForTheNextMillisecond();
    }
  }

  /** Makes the clock move in beforeConfiguration, and keeps when it returns for each result. */
  private static class SlowBeforeConfiguration implements IConfigurationListener {
    // A TestResult is equal only to itself.
    final Map<ITestResult, Long> returnedAt = new ConcurrentHashMap<>();

    @Override
    public void beforeConfiguration(ITestResult tr) {
      waitForTheNextMillisecond();
      returnedAt.put(tr, System.currentTimeMillis());
    }
  }
}
