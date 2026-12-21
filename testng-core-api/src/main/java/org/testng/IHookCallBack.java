package org.testng;

/**
 * The callback that TestNG gives to {@link IHookable#run(IHookCallBack, ITestResult)}. The hook
 * calls {@link #runTestMethod(ITestResult)} to run the test method.
 *
 * <p><b>Only TestNG implements this interface.</b>
 *
 * @see org.testng.IHookable
 * @author cbeust Jan 28, 2006
 */
public interface IHookCallBack {

  /**
   * Runs the test method that TestNG called the hook for.
   *
   * <p>This method does not throw when the test method fails. It sets the failure on {@code
   * testResult}, so that the hook can read it with {@link ITestResult#getThrowable()}. When the
   * test method throws, the failure is the {@link java.lang.reflect.InvocationTargetException} of
   * reflection. When the hook calls this method more than once, TestNG reports the outcome of the
   * last call after {@code run} returns.
   *
   * @param testResult the result that gets the failure of the test method.
   */
  void runTestMethod(ITestResult testResult);

  /**
   * Returns the arguments of the test method.
   *
   * @return the array that TestNG passes to the test method. So when the hook changes an element of
   *     the array before it calls {@link #runTestMethod(ITestResult)}, the test method gets the new
   *     value.
   */
  Object[] getParameters();
}
