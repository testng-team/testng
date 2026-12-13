package org.testng.internal.invokers;

import java.util.Optional;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.testng.IHookable;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.internal.ConstructorOrMethod;

/**
 * Runs a test method or a configuration method that has a time-out. {@code MethodInvocationHelper}
 * runs it on a new thread and waits, or runs it on the current thread while another thread watches
 * the time.
 *
 * <p>When the method has an {@code invocationTimeOut}, one call runs the method {@code
 * invocationCount} times, so the time-out covers all of them. The loop stops at the first
 * invocation that throws, or that the {@link IHookable} does not run. Each call adds one to the
 * current invocation count of the method.
 *
 * <p>When the call catches an exception, it sets the interrupt flag of the current thread. Then it
 * throws a {@link TestNGRuntimeException}. That exception wraps the cause of the caught exception,
 * or the caught exception itself when it has no cause.
 */
public class InvokeMethodRunnable implements Callable<Boolean> {
  private final ITestNGMethod m_method;
  private final Object m_instance;
  private final Object[] m_parameters;
  private final @Nullable IHookable m_hookable;
  private final ITestResult m_testResult;

  /**
   * The time, in milliseconds, at which the call starts, or {@code -1} before it starts. The
   * time-out code uses it to tell a slow test method from a time-out that the start of the thread
   * used up.
   */
  private volatile long m_executionStartMillis = -1;

  /** Set by {@link #stop()}. Read before each invocation starts. */
  private volatile boolean m_stopped;

  /**
   * Creates the runnable.
   *
   * @param thisMethod the method to run.
   * @param instance the instance to run the method on.
   * @param parameters the arguments of the method.
   * @param hookable the {@link IHookable} that runs the method, or {@code null} to call the method
   *     directly.
   * @param testResult the result that the hookable gets.
   */
  public InvokeMethodRunnable(
      ITestNGMethod thisMethod,
      Object instance,
      Object[] parameters,
      @Nullable IHookable hookable,
      ITestResult testResult) {
    m_method = thisMethod;
    m_instance = instance;
    m_parameters = parameters;
    m_hookable = hookable;
    m_testResult = testResult;
  }

  /**
   * Runs the method on the current thread.
   *
   * @return what {@link #call()} returns.
   * @throws TestNGRuntimeException that wraps the exception of {@link #call()}.
   */
  public boolean run() throws TestNGRuntimeException {
    try {
      return call();
    } catch (Exception e) {
      throw new TestNGRuntimeException(e);
    }
  }

  private boolean runOne() {
    boolean invoked;
    RuntimeException t = null;
    try {
      ConstructorOrMethod m = m_method.getConstructorOrMethod();
      if (m_hookable == null) {
        invoked = true;
        MethodInvocationHelper.invokeMethod(m.requireMethod(), m_instance, m_parameters);
      } else {
        invoked =
            MethodInvocationHelper.invokeHookable(
                m_instance, m_parameters, m_hookable, m.requireMethod(), m_testResult);
      }
    } catch (Throwable e) {
      invoked = true;
      Throwable cause = Optional.ofNullable(e.getCause()).orElse(e);
      t = new TestNGRuntimeException(cause);
    }
    if (null != t) {
      Thread.currentThread().interrupt();
      throw t;
    }
    return invoked;
  }

  /**
   * Returns the time at which the call started.
   *
   * @return the time, in milliseconds, or {@code -1} when the call has not started.
   */
  public long getExecutionStartMillis() {
    return m_executionStartMillis;
  }

  @Override
  public Boolean call() throws Exception {
    m_executionStartMillis = System.currentTimeMillis();
    // This method does not change the invocation count. TestInvoker counts the invocations when it
    // has the result, so an invocation that ends after the time-out cannot change the count.
    // With an invocationTimeOut, one call runs all the invocations. Otherwise it runs one.
    int invocations = m_method.getInvocationTimeOut() > 0 ? m_method.getInvocationCount() : 1;
    boolean flag = true;
    for (int i = 0; flag && i < invocations && !m_stopped; i++) {
      flag = runOne();
    }
    return flag;
  }

  /**
   * Stops this call from starting invocations. TestNG calls it when the time-out expires and it
   * stops waiting for the call.
   *
   * <p>The stop is cooperative. The worker reads the flag before each invocation, without a lock,
   * so after this method returns, at most one invocation can still start: the one whose check came
   * before the flag was set. An invocation that has already started runs to its end, and TestNG
   * waits for neither of them. An invocation that ignores the interrupt can thus still be running
   * when TestNG records the time-out and runs the teardown configuration methods.
   */
  public void stop() {
    m_stopped = true;
  }

  /** The unchecked exception that wraps the exception of the method. */
  public static class TestNGRuntimeException extends RuntimeException {

    private static final long serialVersionUID = -8619899270785596231L;

    /**
     * Creates the exception.
     *
     * @param rootCause the exception to wrap.
     */
    public TestNGRuntimeException(Throwable rootCause) {
      super(rootCause);
    }
  }
}
