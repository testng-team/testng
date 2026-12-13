package org.testng.internal.invokers;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.internal.invokers.ITestInvoker.FailureContext;

/**
 * Runs a test method once for each row of its parameter values. {@link MethodRunner} is the
 * implementation.
 */
public interface IMethodRunner {

  /**
   * Runs the rows one after the other. When an invocation fails and its retry analyzer asks for a
   * retry, the retries run before the next row.
   *
   * @param arguments the test method, its instance and the values that its invocations share.
   * @param testInvoker the invoker that runs each invocation.
   * @param context the {@code <test>} of the method.
   * @param invocationCount the invocations of the method still to run. A failure can cancel them.
   *     See {@link ITestInvoker#cancelRemainingInvocations}.
   * @param failure the failures of the method so far.
   * @param allParameterValues the rows. A {@code null} row does not run, but it still takes an
   *     index.
   * @param skipFailedInvocationCounts the {@code skipFailedInvocationCounts} value. With {@code
   *     true}, a failure cancels the invocations still to run.
   * @return the result of each row. For a row that is retried, the results of the retries take the
   *     place of the result of the first attempt.
   */
  List<ITestResult> runInSequence(
      TestMethodArguments arguments,
      ITestInvoker testInvoker,
      ITestContext context,
      AtomicInteger invocationCount,
      FailureContext failure,
      Iterator<Object @Nullable []> allParameterValues,
      boolean skipFailedInvocationCounts);

  /**
   * Runs the rows at the same time. Each row gets a worker on a thread pool. The suite decides
   * which pool the workers use.
   *
   * @param arguments the test method, its instance and the values that its invocations share.
   * @param testInvoker the invoker that runs each invocation.
   * @param context the {@code <test>} of the method.
   * @param invocationCount the invocations of the method still to run. A failure can cancel them.
   *     See {@link ITestInvoker#cancelRemainingInvocations}.
   * @param failure the failures of the method so far.
   * @param allParameterValues the rows. A {@code null} row does not run, but it still takes an
   *     index.
   * @param skipFailedInvocationCounts the {@code skipFailedInvocationCounts} value. With {@code
   *     true}, a failure cancels the invocations still to run.
   * @return the result of each row. For a row that is retried, the results of the retries take the
   *     place of the result of the first attempt.
   */
  List<ITestResult> runInParallel(
      TestMethodArguments arguments,
      ITestInvoker testInvoker,
      ITestContext context,
      AtomicInteger invocationCount,
      FailureContext failure,
      Iterator<Object @Nullable []> allParameterValues,
      boolean skipFailedInvocationCounts);
}
