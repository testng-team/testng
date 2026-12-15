package org.testng.internal.invokers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.xml.XmlSuite;

/**
 * Runs one row of a parallel data provider. {@link MethodRunner#runInParallel} creates one worker
 * for each row that is not null, and runs the workers on a thread pool. A worker calls the test
 * method with its row, retries the call when the retry analyzer asks for it, and then cancels the
 * invocations that remain when {@link ITestInvoker#cancelRemainingInvocations} asks for it. When
 * the row does not fit the method, the worker only reports a failure for the row. Workers compare
 * by the priority of the test method.
 */
public class TestMethodWithDataProviderMethodWorker
    implements Callable<List<ITestResult>>, Comparable<TestMethodWithDataProviderMethodWorker> {

  private final ITestNGMethod m_testMethod;

  /**
   * Gives the parameter values of the row. The worker calls it in {@link #call()}, on its own
   * thread, and not on the thread that creates the workers. A resolver can tie what it creates to
   * the thread that it runs on. So it must run on the thread that calls the test method.
   */
  private final Supplier<Object[]> m_parameterValues;

  /**
   * The row as the data provider gave it. The worker puts it in the failure when the row does not
   * fit the method.
   */
  private final Object[] m_row;

  private final Object m_instance;
  private final Map<String, String> m_parameters;
  private final ITestClass m_testClass;
  private final ITestNGMethod[] m_beforeMethods;
  private final ITestNGMethod[] m_afterMethods;
  private final ConfigurationGroupMethods m_groupMethods;
  private final ITestContext m_testContext;
  private int m_parameterIndex;
  private final boolean m_skipFailedInvocationCounts;
  private final AtomicInteger m_invocationCount;
  private final ITestInvoker m_testInvoker;

  private final List<ITestResult> m_testResults = new ArrayList<>();
  private int m_failureCount;

  /**
   * The failure count of each row of the method. All the workers of the method share it, in each
   * invocation of the method, as the rows in sequence do.
   */
  private final Map<Object, AtomicInteger> m_failuresOfEachRow;

  /**
   * Creates a worker for one row.
   *
   * @param testInvoker runs the test method.
   * @param testMethod the test method.
   * @param parameterIndex the index of the row in the data provider.
   * @param row the row as the data provider gave it.
   * @param parameterValues gives the parameter values of the row, on the thread of the worker.
   * @param instance the instance to call the test method on.
   * @param parameters the testng.xml parameters.
   * @param testClass the test class.
   * @param beforeMethods the before-method configuration methods.
   * @param afterMethods the after-method configuration methods.
   * @param groupMethods the before-groups and after-groups configuration methods.
   * @param testContext the context of the {@code <test>}.
   * @param skipFailedInvocationCounts the skipFailedInvocationCounts setting.
   * @param invocationCount the invocations of the method that remain. The workers share it.
   * @param failureCount the failure count of the method when the worker is created.
   * @param failuresOfEachRow the failure count of each row. The workers share it.
   */
  public TestMethodWithDataProviderMethodWorker(
      ITestInvoker testInvoker,
      ITestNGMethod testMethod,
      int parameterIndex,
      Object[] row,
      Supplier<Object[]> parameterValues,
      Object instance,
      Map<String, String> parameters,
      ITestClass testClass,
      ITestNGMethod[] beforeMethods,
      ITestNGMethod[] afterMethods,
      ConfigurationGroupMethods groupMethods,
      ITestContext testContext,
      boolean skipFailedInvocationCounts,
      AtomicInteger invocationCount,
      int failureCount,
      Map<Object, AtomicInteger> failuresOfEachRow) {
    this.m_testInvoker = testInvoker;
    m_testMethod = testMethod;
    m_parameterIndex = parameterIndex;
    m_row = row;
    m_parameterValues = parameterValues;
    m_instance = instance;
    m_parameters = parameters;
    m_testClass = testClass;
    m_beforeMethods = beforeMethods;
    m_afterMethods = afterMethods;
    m_groupMethods = groupMethods;
    m_skipFailedInvocationCounts = skipFailedInvocationCounts;
    m_testContext = testContext;
    m_invocationCount = invocationCount;
    m_failureCount = failureCount;
    m_failuresOfEachRow = failuresOfEachRow;
  }

  @Override
  public List<ITestResult> call() {
    List<ITestResult> tmpResults = new ArrayList<>();
    long start = System.currentTimeMillis();
    Object[] parameterValues;
    try {
      parameterValues = m_parameterValues.get();
    } catch (TestNGException rowDoesNotFit) {
      // If the worker threw it, the join in MethodRunner would throw it in place of the results of
      // the other rows. So the worker reports it as the failure of this row. The results of the
      // other rows still count.
      m_testResults.add(m_testInvoker.failRowThatDoesNotFit(m_testMethod, m_row, rowDoesNotFit));
      return m_testResults;
    }
    XmlSuite suite = m_testContext.getSuite().getXmlSuite();

    final ITestInvoker.FailureContext failure =
        new ITestInvoker.FailureContext(m_failuresOfEachRow);
    failure.count.set(m_failureCount);
    try {
      tmpResults.add(
          m_testInvoker.invokeTestMethod(
              new TestMethodArguments.Builder()
                  .usingInstance(m_instance)
                  .forTestMethod(m_testMethod)
                  .withParameterValues(parameterValues)
                  .withParametersIndex(m_parameterIndex)
                  .withParameters(m_parameters)
                  .forTestClass(m_testClass)
                  .usingBeforeMethods(m_beforeMethods)
                  .usingAfterMethods(m_afterMethods)
                  .usingGroupMethods(m_groupMethods)
                  .build(),
              suite,
              failure));
    } finally {
      m_failureCount = failure.count.get();
      if (failure.instances.isEmpty()) {
        m_testResults.addAll(tmpResults);
      } else {
        for (Object instance : failure.instances) {
          List<ITestResult> retryResults = new ArrayList<>();

          m_failureCount =
              m_testInvoker
                  .retryFailed(
                      new TestMethodArguments.Builder()
                          .usingInstance(instance)
                          .forTestMethod(m_testMethod)
                          .withParameterValues(parameterValues)
                          .withParametersIndex(m_parameterIndex)
                          .withParameters(m_parameters)
                          .forTestClass(m_testClass)
                          .usingBeforeMethods(m_beforeMethods)
                          .usingAfterMethods(m_afterMethods)
                          .usingGroupMethods(m_groupMethods)
                          .build(),
                      retryResults,
                      m_failureCount,
                      m_testContext)
                  .count
                  .get();
          m_testResults.addAll(retryResults);
        }
      }

      // After a failure, cancel the invocations of invocationCount that remain, when the method
      // or the <test> asks for it.
      m_testResults.addAll(
          m_testInvoker.cancelRemainingInvocations(
              m_testMethod,
              m_invocationCount,
              m_failureCount,
              m_skipFailedInvocationCounts,
              parameterValues,
              start));
    }
    m_parameterIndex++;

    return m_testResults;
  }

  @Override
  public int compareTo(TestMethodWithDataProviderMethodWorker o) {
    return Integer.compare(this.m_testMethod.getPriority(), o.m_testMethod.getPriority());
  }
}
