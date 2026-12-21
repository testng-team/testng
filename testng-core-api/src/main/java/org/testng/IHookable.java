package org.testng;

/**
 * A hook that TestNG calls in place of a test method. To run the test method, {@code run} calls
 * {@link IHookCallBack#runTestMethod(ITestResult)}.
 *
 * <p>TestNG uses the test instance as the hook when the test class implements this interface.
 * Otherwise it uses a listener that implements this interface, when one is registered. TestNG keeps
 * one such listener.
 *
 * <p>So the test instance is not the hook for a test method that its class inherits from a
 * superclass that does not implement this interface. A registered listener can still be the hook
 * for it (GITHUB-3893).
 *
 * <p>When {@code run} neither runs the test method nor sets a status on the result, TestNG can
 * report the test method as failed, with a {@link TestNotInvokedException}.
 *
 * <p>For example, a hook can run each test method as a JAAS subject:
 *
 * <pre>{@code
 * public void run(IHookCallBack callBack, ITestResult testResult) {
 *   // A @BeforeClass method can create the subject.
 *   Subject.doAs(subject, (PrivilegedAction<Void>) () -> {
 *     callBack.runTestMethod(testResult);
 *     return null;
 *   });
 * }
 * }</pre>
 *
 * @author cbeust Jan 28, 2006
 */
public interface IHookable extends ITestNGListener {

  /**
   * Runs in place of a test method.
   *
   * @param callBack the object that runs the test method.
   * @param testResult the result of the test method.
   */
  void run(IHookCallBack callBack, ITestResult testResult);
}
