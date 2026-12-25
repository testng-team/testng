package org.testng.listeners.samples.issue4034;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.testng.IClassListener;
import org.testng.IConfigurationListener;
import org.testng.IDataProviderInterceptor;
import org.testng.IDataProviderListener;
import org.testng.IDataProviderMethod;
import org.testng.IExecutionListener;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.IMethodInstance;
import org.testng.IMethodInterceptor;
import org.testng.ISuite;
import org.testng.ISuiteListener;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;

/** Abstract, because TestNG keeps one listener of each class. */
public abstract class Recorder
    implements IExecutionListener,
        ISuiteListener,
        ITestListener,
        IClassListener,
        IConfigurationListener,
        IDataProviderInterceptor,
        IDataProviderListener,
        IInvokedMethodListener,
        IMethodInterceptor {

  private final String name;
  private Map<String, List<String>> calls;

  protected Recorder(String name) {
    this.name = name;
  }

  public String name() {
    return name;
  }

  public void recordTo(Map<String, List<String>> target) {
    calls = target;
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

  @Override
  public void onTestFailure(ITestResult result) {
    record("onTestFailure");
  }

  @Override
  public void onTestFailedButWithinSuccessPercentage(ITestResult result) {
    record("onTestFailedButWithinSuccessPercentage");
  }

  @Override
  public void onTestFailedWithTimeout(ITestResult result) {
    record("onTestFailedWithTimeout");
  }

  @Override
  public void onTestSkipped(ITestResult result) {
    record("onTestSkipped");
  }

  @Override
  public void onConfigurationFailure(ITestResult result) {
    record("onConfigurationFailure");
  }

  @Override
  public void onConfigurationSkip(ITestResult result) {
    record("onConfigurationSkip");
  }

  @Override
  public List<IMethodInstance> intercept(List<IMethodInstance> methods, ITestContext context) {
    record("intercept(methods)");
    return methods;
  }

  @Override
  public Iterator<Object[]> intercept(
      Iterator<Object[]> original,
      IDataProviderMethod dataProvider,
      ITestNGMethod method,
      ITestContext context) {
    record("intercept(rows)");
    return original;
  }
}
