package org.testng.internal.invokers;

import org.testng.IInvokedMethod;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;

/**
 * A test method or a configuration method, with its result and a time. The invoked-method listeners
 * get one for each call. By default, they also get one for a test method that TestNG skips. {@link
 * org.testng.ISuite#getAllInvokedMethods()} also returns these. It reads the method from the
 * result.
 */
public class InvokedMethod implements IInvokedMethod {

  private final long m_date;
  private final ITestResult m_testResult;

  /**
   * Creates the record of a call.
   *
   * @param date a time in milliseconds, which {@link #getDate()} returns.
   * @param testResult the result of the call.
   */
  public InvokedMethod(long date, ITestResult testResult) {
    m_date = date;
    m_testResult = testResult;
  }

  @Override
  public boolean isTestMethod() {
    return m_testResult.getMethod().isTest();
  }

  @Override
  public String toString() {
    StringBuilder result = new StringBuilder().append(m_testResult.getMethod());
    for (Object p : m_testResult.getParameters()) {
      result.append(p).append(" ");
    }
    Object instance = m_testResult.getInstance();
    result.append(" ").append(instance != null ? instance.hashCode() : " <static>");

    return result.toString();
  }

  @Override
  public boolean isConfigurationMethod() {
    return TestNgMethodUtils.isConfigurationMethod(m_testResult.getMethod());
  }

  @Override
  public ITestNGMethod getTestMethod() {
    return m_testResult.getMethod();
  }

  @Override
  public long getDate() {
    return m_date;
  }

  @Override
  public ITestResult getTestResult() {
    return m_testResult;
  }
}
