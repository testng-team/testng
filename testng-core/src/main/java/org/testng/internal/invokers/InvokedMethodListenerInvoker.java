package org.testng.internal.invokers;

import static org.testng.internal.invokers.InvokedMethodListenerMethod.AFTER_INVOCATION;
import static org.testng.internal.invokers.InvokedMethodListenerMethod.BEFORE_INVOCATION;

import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestContext;
import org.testng.ITestResult;

/**
 * Calls one method of an {@link IInvokedMethodListener}: {@code beforeInvocation} or {@code
 * afterInvocation}.
 *
 * @author Ansgar Konermann
 */
public class InvokedMethodListenerInvoker {

  private final InvokedMethodListenerMethod m_listenerMethod;
  private final ITestContext m_testContext;
  private final ITestResult m_testResult;

  /**
   * Creates an invoker that calls {@code listenerMethod} on listeners.
   *
   * @param listenerMethod the listener method to call.
   * @param testResult the result to pass to the listener method.
   * @param testContext the test context to pass to the form of the listener method that takes one.
   */
  public InvokedMethodListenerInvoker(
      InvokedMethodListenerMethod listenerMethod,
      ITestResult testResult,
      ITestContext testContext) {
    m_listenerMethod = listenerMethod;
    m_testContext = testContext;
    m_testResult = testResult;
  }

  /**
   * Calls the method that the constructor names on a listener. It calls both forms of that method:
   * first the form without the test context, then the form with it.
   *
   * @param listenerInstance the listener.
   * @param invokedMethod the call to pass to {@link
   *     IInvokedMethodListener#beforeInvocation(IInvokedMethod, ITestResult)}, {@link
   *     IInvokedMethodListener#afterInvocation(IInvokedMethod, ITestResult)}, {@link
   *     IInvokedMethodListener#beforeInvocation(IInvokedMethod, ITestResult, ITestContext)} or
   *     {@link IInvokedMethodListener#afterInvocation(IInvokedMethod, ITestResult, ITestContext)}.
   */
  public void invokeListener(
      IInvokedMethodListener listenerInstance, IInvokedMethod invokedMethod) {
    if (this.m_listenerMethod == BEFORE_INVOCATION) {
      listenerInstance.beforeInvocation(invokedMethod, m_testResult);
      listenerInstance.beforeInvocation(invokedMethod, m_testResult, m_testContext);
    }
    if (this.m_listenerMethod == AFTER_INVOCATION) {
      listenerInstance.afterInvocation(invokedMethod, m_testResult);
      listenerInstance.afterInvocation(invokedMethod, m_testResult, m_testContext);
    }
  }
}
