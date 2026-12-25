package org.testng.internal.invokers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.testng.IInvokedMethod;
import org.testng.IParameterResolver;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.IConfiguration;
import org.testng.internal.result.ITestResultNotifier;
import org.testng.xml.XmlSuite;

/** Runs test methods, and reports their results. {@link TestInvoker} is the implementation. */
public interface ITestInvoker {

  /**
   * The failures of one test method, and the instances to retry. TestNG passes it from one
   * invocation of the method to the next.
   */
  class FailureContext {

    AtomicInteger count = new AtomicInteger(0);
    List<Object> instances = new ArrayList<>();
    /**
     * The mark that leaves out some recorded configuration failures for the current attempt. A
     * failure does not count when the current thread recorded it up to the mark. While an attempt
     * retries a failed test method, it is a mark from {@link IConfigInvoker#currentFailureMark()}.
     * Otherwise it is {@link IConfigInvoker#NO_IGNORED_FAILURES}.
     */
    long ignoredFailureMark = IConfigInvoker.NO_IGNORED_FAILURES;

    /**
     * The failures of each row of a data-driven method. The workers of a parallel data provider
     * share it with the context of the whole method, so it must be thread safe.
     */
    final Map<Object, AtomicInteger> counter;

    /** Creates a context with no failures. */
    public FailureContext() {
      this(new ConcurrentHashMap<>());
    }

    /** Creates a context that counts the failures of each row in {@code counter}. */
    FailureContext(Map<Object, AtomicInteger> counter) {
      this.counter = counter;
    }

    /**
     * Returns a context that shares the failure count and the row counts of this one, and has no
     * instance to retry. In {@link IMethodRunner#runInSequence}, the rows after a retry run with
     * it. So a row is retried only when its own failure asks for it.
     */
    FailureContext withoutInstances() {
      FailureContext shared = new FailureContext(counter);
      shared.count = count;
      return shared;
    }
  }

  /**
   * Runs a test method on one instance, with each of its invocations. It reports the method as
   * skipped when a dependency of the method does not let it run.
   *
   * @param testMethod the test method.
   * @param groupMethods the group configuration methods of the {@code <test>}.
   * @param instance the test instance, or {@code null}.
   * @param context the {@code <test>} of the method.
   * @return the results. Empty when the method is disabled.
   * @throws IllegalArgumentException when the method has no test class.
   */
  List<ITestResult> invokeTestMethods(
      ITestNGMethod testMethod,
      ConfigurationGroupMethods groupMethods,
      @Nullable Object instance,
      ITestContext context);

  /**
   * Runs a test method once, with the configuration methods around it. The before-groups and
   * before-method methods run before it. The after-method methods run after it. The after-groups
   * methods run after it too, unless the retry analyzer asks for another attempt. With an {@code
   * invocationTimeOut}, this one call runs the method {@code invocationCount} times. See {@link
   * InvokeMethodRunnable}.
   *
   * @param arguments the test method, its instance and its parameter values.
   * @param suite the suite of the method.
   * @param failureContext the failures of the method so far.
   * @return the result of the invocation.
   */
  ITestResult invokeTestMethod(
      TestMethodArguments arguments, XmlSuite suite, FailureContext failureContext);

  /**
   * Retries a failed invocation while the retry analyzer of the method asks for another attempt.
   *
   * @param arguments the invocation to retry.
   * @param result the list that gets the result of each attempt.
   * @param failureCount the failures of the method so far.
   * @param testContext the {@code <test>} of the method.
   * @return a context with the failure count after the retries.
   */
  FailureContext retryFailed(
      TestMethodArguments arguments,
      List<ITestResult> result,
      int failureCount,
      ITestContext testContext);

  /**
   * Passes a result to the test listeners. A started result goes to them in the order of {@code
   * ListenerOrderDeterminer.order}. A finished result goes to them in the reversed order.
   *
   * <p>{@code SuiteRunner} can freeze the results of the {@code <test>} when the {@code <test>}
   * stops before its end. A call of {@link TestInvoker} that starts after the freeze passes nothing
   * to the listeners.
   *
   * @param tr the result.
   */
  void runTestResultListener(ITestResult tr);

  /**
   * Returns the {@link IParameterResolver}s for the methods that this invoker runs. A caller that
   * builds the arguments of an invocation, such as {@link IMethodRunner}, uses them for the
   * parameters that TestNG does not resolve itself.
   *
   * @return the resolvers.
   */
  Collection<IParameterResolver> getParameterResolvers();

  /**
   * Reports a data provider row that does not fit the method as a failure of its own. The result
   * carries the row, and the exception as it was thrown. The caller keeps the result with its other
   * results.
   *
   * @param testMethod the test method.
   * @param row the row that does not fit.
   * @param cause the exception that says why.
   * @return the failed result.
   */
  ITestResult failRowThatDoesNotFit(ITestNGMethod testMethod, Object[] row, TestNGException cause);

  /**
   * Registers a skipped result for an invocation that has no resolved values. The result has no
   * parameter values.
   *
   * @param testMethod the test method.
   * @param start the start time, in milliseconds.
   * @param throwable the reason for the skip, or {@code null}.
   * @return the skipped result.
   */
  default ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod, long start, @Nullable Throwable throwable) {
    return registerSkippedTestResult(testMethod, start, throwable, new Object[0]);
  }

  /**
   * Registers the result of an invocation that does not run, and tells the listeners that it
   * starts.
   *
   * <p>It sets the values before it tells the listeners. So a listener that reads {@link
   * ITestResult#getParameters()} in {@code onTestStart} sees the values that the result is reported
   * with.
   *
   * <p>When a listener throws a {@code SkipException} from {@code onTestStart}, the result stays
   * skipped, with the throwable that it already has.
   *
   * @param testMethod the test method.
   * @param start the start time, in milliseconds.
   * @param throwable the reason for the skip, or {@code null}.
   * @param parameterValues the values that the invocation would run with. Empty when TestNG
   *     resolved no values for it.
   * @return the skipped result.
   */
  ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod,
      long start,
      @Nullable Throwable throwable,
      Object[] parameterValues);

  /**
   * Registers a skipped result in place of an invocation that TestNG already built. It takes both
   * the values and the attributes from {@code source}, so the two always match.
   *
   * @param testMethod the test method.
   * @param start the start time, in milliseconds.
   * @param throwable the reason for the skip, or {@code null}.
   * @param source the result of the invocation that does not run.
   * @return the skipped result.
   */
  ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod, long start, @Nullable Throwable throwable, ITestResult source);

  /**
   * Tells the listeners about a skipped result. The invoked-method listeners get it only when
   * {@code alwaysRunListeners} is on. The test listeners get it as {@link #runTestResultListener}
   * says.
   *
   * @param r the skipped result.
   * @param invokedMethod the invoked method for the invoked-method listeners.
   */
  void invokeListenersForSkippedTestResult(ITestResult r, IInvokedMethod invokedMethod);

  /**
   * Cancels the invocations of {@code invocationCount} that remain after a failed invocation. It
   * does so when {@code skipFailedInvocationCounts} is true, or when {@link
   * ITestNGMethod#skipFailedInvocations()} returns true.
   *
   * <p>Only this method cancels them. So a cancelled invocation is reported the same way whether
   * the data provider is parallel or not. {@link IMethodRunner#runInSequence} and {@link
   * TestMethodWithDataProviderMethodWorker} both call it, with the same counter.
   *
   * @param testMethod the test method.
   * @param remaining the counter of the invocations still to run, which the rows share. Each
   *     cancelled invocation takes one from it, so the invocations that remain do not run. A caller
   *     that finds no invocation left cancels nothing, because another caller already cancelled
   *     them.
   * @param failureCount the failures of the method so far. With none, it cancels nothing.
   * @param skipFailedInvocationCounts the {@code skipFailedInvocationCounts} value.
   * @param parameterValues the row that the failed invocation ran with. The cancelled invocations
   *     would run again with it.
   * @param start the start time of the cancelled results, in milliseconds.
   * @return one result for each cancelled invocation. Empty when there is nothing to cancel.
   */
  default List<ITestResult> cancelRemainingInvocations(
      ITestNGMethod testMethod,
      AtomicInteger remaining,
      int failureCount,
      boolean skipFailedInvocationCounts,
      Object[] parameterValues,
      long start) {
    if (failureCount <= 0 || !(skipFailedInvocationCounts || testMethod.skipFailedInvocations())) {
      return new ArrayList<>();
    }
    List<ITestResult> cancelled = new ArrayList<>();
    while (remaining.getAndDecrement() > 0) {
      cancelled.add(registerCancelledInvocation(testMethod, start, parameterValues));
    }
    return cancelled;
  }

  private ITestResult registerCancelledInvocation(
      ITestNGMethod testMethod, long start, Object[] parameterValues) {
    ITestResult result = registerSkippedTestResult(testMethod, start, null, parameterValues);
    // The notifier fills ITestContext, and the built-in reporters read from it. The return value
    // of the callers does not reach the notifier.
    getNotifier().addSkippedTest(testMethod, result);
    invokeListenersForSkippedTestResult(
        result, new InvokedMethod(System.currentTimeMillis(), result));
    return result;
  }

  /**
   * Returns the notifier that keeps the results of the {@code <test>}.
   *
   * @return the notifier.
   */
  ITestResultNotifier getNotifier();

  /**
   * Returns the configuration of the TestNG run.
   *
   * @return the configuration.
   */
  IConfiguration getConfiguration();

  /**
   * Returns the runner that runs the rows of a test method.
   *
   * @return a new {@link MethodRunner}, by default.
   */
  default IMethodRunner getRunner() {
    return new MethodRunner();
  }
}
