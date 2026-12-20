package org.testng.internal.invokers;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.IConfigurable;
import org.testng.IConfigureCallBack;
import org.testng.IHookCallBack;
import org.testng.IHookable;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.TestNotInvokedException;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.IConfiguration;
import org.testng.internal.MethodHelper;
import org.testng.internal.Utils;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.collections.ArrayIterator;
import org.testng.internal.collections.CloseableIterator;
import org.testng.internal.collections.OneToTwoDimArrayIterator;
import org.testng.internal.collections.Pair;
import org.testng.internal.collections.ResourceAwareIterator;
import org.testng.internal.invokers.InvokeMethodRunnable.TestNGRuntimeException;
import org.testng.internal.thread.TestNGThreadFactory;
import org.testng.internal.thread.ThreadExecutionException;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.internal.thread.ThreadUtil;
import org.testng.xml.XmlSuite;

/**
 * Calls test methods, configuration methods and data providers by reflection, with or without a
 * time-out.
 */
public class MethodInvocationHelper {

  /**
   * The shortest time, in milliseconds, that TestNG waits for a worker thread to start a method
   * that has a time-out. When it runs out, TestNG reports that the thread did not start, not that
   * the method was slow. This time does not count against the time-out of the method. The real
   * limit is the larger of this value and the time-out.
   */
  private static final long TIMEOUT_STARTUP_GRACE_MILLIS = 10_000;

  /**
   * How often, in milliseconds, TestNG checks whether the worker thread started the method. The
   * clock of the time-out starts when the method starts, whatever this step is. A short step lets
   * TestNG see the start soon. So TestNG reports a method that hangs at once close to its time-out.
   * TestNG does not make sure that the method stops.
   */
  private static final long TIMEOUT_STARTUP_POLL_MILLIS = 10;

  /**
   * Calls a method by reflection, and turns a checked exception into an unchecked one.
   *
   * @param thisMethod the method.
   * @param instance the instance, or {@code null} for a static method.
   * @param parameters the arguments.
   * @return what the method returns.
   * @throws RuntimeException that wraps the cause of the {@link InvocationTargetException} or
   *     {@link IllegalAccessException}.
   */
  protected static Object invokeMethodNoCheckedException(
      Method thisMethod, @Nullable Object instance, List<Object> parameters) {
    try {
      return invokeMethod(thisMethod, instance, parameters);
    } catch (InvocationTargetException | IllegalAccessException e) {
      // Do not throw a TestNGException here. Then the test would not be reported as a skip or a
      // failure.
      throw new RuntimeException(e.getCause());
    }
  }

  /**
   * Calls a configuration method, with its time-out when it has one.
   *
   * @param tm the method.
   * @param method the method to call.
   * @param targetInstance the instance.
   * @param params the arguments.
   * @param testResult the result of the call. A failure with a time-out sets the status {@code
   *     FAILURE} on it.
   * @param config the configuration of the TestNG run.
   * @throws Throwable the failure of the method. With no time-out, it is the {@link
   *     InvocationTargetException} of reflection. With a time-out, it is the cause of the exception
   *     on the result, or that exception when it has no cause. A {@link ThreadExecutionException}
   *     from a new thread also goes to the caller.
   */
  protected static void invokeMethodConsideringTimeout(
      ITestNGMethod tm,
      ConstructorOrMethod method,
      Object targetInstance,
      Object[] params,
      ITestResult testResult,
      IConfiguration config)
      throws Throwable {
    if (MethodHelper.calculateTimeOut(tm) <= 0) {
      MethodInvocationHelper.invokeMethod(method.requireMethod(), targetInstance, params);
    } else {
      MethodInvocationHelper.invokeWithTimeout(config, tm, targetInstance, params, testResult);
      if (!testResult.isSuccess()) {
        // The method failed or timed out. Each result that invokeWithTimeout leaves unsuccessful
        // has a throwable.
        Throwable ex =
            Objects.requireNonNull(
                testResult.getThrowable(), "a failed invocation records what it failed with");
        testResult.setStatus(ITestResult.FAILURE);
        Throwable cause = ex.getCause() == null ? ex : ex.getCause();
        testResult.setThrowable(cause);
        throw cause;
      }
    }
  }

  /**
   * Calls a method by reflection. See {@link #invokeMethod(Method, Object, Object[])}.
   *
   * @param thisMethod the method.
   * @param instance the instance, or {@code null} for a static method.
   * @param parameters the arguments.
   * @return what the method returns.
   * @throws InvocationTargetException when the method throws.
   * @throws IllegalAccessException when the method cannot be called.
   */
  protected static Object invokeMethod(
      Method thisMethod, @Nullable Object instance, List<Object> parameters)
      throws InvocationTargetException, IllegalAccessException {
    return invokeMethod(thisMethod, instance, parameters.toArray(new Object[0]));
  }

  /**
   * Calls a method by reflection. It makes a method that is not public accessible.
   *
   * <p>The class of the instance can be neither the class of the method nor a subclass of it. For
   * example, an {@code IObjectFactory} can load it with another class loader. Then this method
   * calls a method with the same name and parameter types on the class of the instance or on one of
   * its superclasses. A static method runs as it is.
   *
   * @param thisMethod the method.
   * @param instance the instance, or {@code null} for a static method.
   * @param parameters the arguments.
   * @return what the method returns.
   * @throws InvocationTargetException when the method throws.
   * @throws IllegalAccessException when the method cannot be called.
   * @throws RuntimeException when the class of the instance has no matching method.
   * @throws TestNGException when the method cannot be made accessible.
   */
  protected static Object invokeMethod(
      Method thisMethod, @Nullable Object instance, Object[] parameters)
      throws InvocationTargetException, IllegalAccessException {
    Utils.checkInstanceOrStatic(instance, thisMethod);

    // TESTNG-326. An IObjectFactory can load the class of the instance with another class loader.
    // Then the class of the instance does not match the class of the method.
    if (instance != null && !thisMethod.getDeclaringClass().isAssignableFrom(instance.getClass())) {
      // The method cannot run on this instance as it is.
      boolean isStatic = Modifier.isStatic(thisMethod.getModifiers());
      if (!isStatic) {
        // Find a method with the same name and parameter types on the class of the instance.
        Class<?> clazz = instance.getClass();
        try {
          thisMethod = clazz.getMethod(thisMethod.getName(), thisMethod.getParameterTypes());
        } catch (Exception e) {
          // The method can be private. Look for it in the declared methods of the class and of
          // its superclasses.
          boolean found = false;
          for (; clazz != null; clazz = clazz.getSuperclass()) {
            try {
              thisMethod =
                  clazz.getDeclaredMethod(thisMethod.getName(), thisMethod.getParameterTypes());
              found = true;
              break;
            } catch (Exception e2) {
            }
          }
          if (!found) {
            // No matching method.
            if (thisMethod.getDeclaringClass().equals(instance.getClass())) {
              throw new RuntimeException(
                  "Can't invoke method " + thisMethod + ", probably due to classloader mismatch");
            }
            throw new RuntimeException(
                "Can't invoke method "
                    + thisMethod
                    + " on this instance of "
                    + instance.getClass()
                    + " due to class mismatch");
          }
        }
      }
    }

    if (!Modifier.isPublic(thisMethod.getModifiers()) || !canAccess(thisMethod)) {
      try {
        thisMethod.setAccessible(true);
      } catch (SecurityException e) {
        throw new TestNGException(thisMethod.getName() + " must be public", e);
      }
    }
    return thisMethod.invoke(instance, parameters);
  }

  @SuppressWarnings("deprecation")
  private static boolean canAccess(Method thisMethod) {
    return thisMethod.isAccessible();
  }

  /**
   * Calls a data provider, and returns its rows. A data provider parameter can be of these types:
   * the {@link Method}, {@link Constructor}, {@link ConstructorOrMethod} or {@link ITestNGMethod}
   * of the test method, the {@link ITestContext}, or the {@link Class} that declares the test
   * method. A parameter with {@code @TestInstance} gets {@code fedInstance}.
   *
   * @param instance the instance of the data provider, or {@code null} when it is static.
   * @param dataProvider the data provider method.
   * @param method the test method.
   * @param testContext the test context.
   * @param fedInstance the value for a parameter with {@code @TestInstance}, or {@code null}.
   * @param annotationFinder the finder that reads {@code @TestInstance}.
   * @return an iterator of rows. Closing it closes a {@code Stream} that the data provider returns.
   * @throws TestNGException when the data provider returns {@code null}, returns a type that TestNG
   *     does not support, or has a parameter of another type.
   * @throws RuntimeException that wraps the exception of the data provider.
   */
  @SuppressWarnings("unchecked")
  public static CloseableIterator<Object @Nullable []> invokeDataProvider(
      @Nullable Object instance,
      Method dataProvider,
      ITestNGMethod method,
      ITestContext testContext,
      @Nullable Object fedInstance,
      IAnnotationFinder annotationFinder) {
    List<Object> parameters =
        getParameters(dataProvider, method, testContext, fedInstance, annotationFinder);
    Object result = invokeMethodNoCheckedException(dataProvider, instance, parameters);
    if (result == null) {
      throw new TestNGException("Data Provider " + dataProvider + " returned a null value");
    }
    // Turn an Object[][] or an Object[] into an iterator of rows.
    if (result instanceof Object[][]) {
      return new ResourceAwareIterator<>(new ArrayIterator((Object[][]) result), null);
    } else if (result instanceof Object[]) {
      return new ResourceAwareIterator<>(new OneToTwoDimArrayIterator((Object[]) result), null);
    } else if (result instanceof Iterator) {
      return ResourceAwareIterator.forDataProvider(
          (Iterator<Object>) result, dataProvider.getGenericReturnType(), null);
    } else if (result instanceof Stream) {
      // A Stream must be closed after its rows are read. So pass it to the iterator as the
      // resource to close. The rows come from the iterator of the Stream, one at a time, and not
      // from a list of all of them.
      Stream<Object> stream = (Stream<Object>) result;
      return ResourceAwareIterator.forDataProvider(
          stream.iterator(), dataProvider.getGenericReturnType(), stream);
    }
    throw new TestNGException(
        "Data Provider "
            + dataProvider
            + " must return"
            + " either Object[][] or Object[] or Iterator<Object[]> or Iterator<Object>"
            + " or Stream<Object[]> or Stream<Object>, not "
            + dataProvider.getReturnType());
  }

  private static List<Object> getParameters(
      Method dataProvider,
      ITestNGMethod method,
      ITestContext testContext,
      @Nullable Object fedInstance,
      IAnnotationFinder annotationFinder) {
    // Fill each parameter of the data provider. A parameter that TestNG cannot fill is an error.
    List<Object> parameters = new ArrayList<>();
    Collection<Pair<Integer, Class<?>>> unresolved = new ArrayList<>();
    ConstructorOrMethod com = method.getConstructorOrMethod();
    int i = 0;
    for (Class<?> cls : dataProvider.getParameterTypes()) {
      if (cls.equals(Method.class)) {
        parameters.add(com.getMethod());
      } else if (cls.equals(Constructor.class)) {
        parameters.add(com.getConstructor());
      } else if (cls.equals(ConstructorOrMethod.class)) {
        parameters.add(com);
      } else if (cls.equals(ITestNGMethod.class)) {
        parameters.add(method);
      } else if (cls.equals(ITestContext.class)) {
        parameters.add(testContext);
      } else if (cls.equals(Class.class)) {
        parameters.add(com.getDeclaringClass());
      } else {
        boolean isTestInstance = annotationFinder.hasTestInstance(dataProvider, i);
        if (isTestInstance) {
          parameters.add(fedInstance);
        } else {
          unresolved.add(new Pair<>(i, cls));
        }
      }
      i++;
    }
    if (!unresolved.isEmpty()) {
      StringBuilder sb = new StringBuilder();
      sb.append("Some DataProvider ").append(dataProvider).append(" parameters unresolved: ");
      for (Pair<Integer, Class<?>> pair : unresolved) {
        sb.append(" at ").append(pair.first()).append(" type ").append(pair.second()).append("\n");
      }
      throw new TestNGException(sb.toString());
    }
    return parameters;
  }

  /**
   * Runs a test method through an {@link IHookable}. The hookable decides whether to call the
   * method.
   *
   * @param testInstance the test instance.
   * @param parameters the arguments.
   * @param hookable the hookable.
   * @param thisMethod the test method.
   * @param testResult the result that the hookable gets.
   * @return whether the hookable called the method.
   * @throws Throwable the exception of the last call of the method, as reflection throws it,
   *     usually an {@link InvocationTargetException}. An exception from the hookable itself also
   *     goes to the caller.
   */
  protected static boolean invokeHookable(
      final Object testInstance,
      final Object[] parameters,
      final IHookable hookable,
      final Method thisMethod,
      final ITestResult testResult)
      throws Throwable {
    final AtomicReference<@Nullable Throwable> error = new AtomicReference<>();
    AtomicBoolean wasCalled = new AtomicBoolean(false);

    IHookCallBack callback =
        new IHookCallBack() {
          @Override
          public void runTestMethod(ITestResult tr) {
            try {
              wasCalled.set(true);
              invokeMethod(thisMethod, testInstance, parameters);
              error.set(null);
              tr.setThrowable(null);
            } catch (Throwable t) {
              error.set(t);
              tr.setThrowable(t); // The IHookable can read the throwable.
            }
          }

          @Override
          public Object[] getParameters() {
            return parameters;
          }
        };
    hookable.run(callback, testResult);
    Throwable thrown = error.get();
    if (thrown != null) {
      throw thrown;
    }
    return wasCalled.get();
  }

  /**
   * Runs a method with its time-out, with no {@link IHookable}. See {@link
   * #invokeWithTimeout(IConfiguration, ITestNGMethod, Object, Object[], ITestResult, IHookable)}.
   *
   * @param config the configuration of the TestNG run.
   * @param tm the method.
   * @param instance the instance.
   * @param parameterValues the arguments.
   * @param testResult the result of the call.
   * @throws InterruptedException when the wait is interrupted.
   * @throws ThreadExecutionException when the method throws on a new thread.
   */
  protected static void invokeWithTimeout(
      IConfiguration config,
      ITestNGMethod tm,
      Object instance,
      Object[] parameterValues,
      ITestResult testResult)
      throws InterruptedException, ThreadExecutionException {
    invokeWithTimeout(config, tm, instance, parameterValues, testResult, null);
  }

  /**
   * Runs a method with its time-out. When the current thread is a TestNG thread, and the parallel
   * mode of the {@code <test>} is not {@code tests}, the method runs on the current thread while
   * another thread watches the time. Otherwise the method runs on a new thread, and the current
   * thread waits.
   *
   * @param config the configuration of the TestNG run.
   * @param tm the method.
   * @param instance the instance.
   * @param parameterValues the arguments.
   * @param testResult the result of the call. On the current thread, it gets the status, and the
   *     exception of a failure or a time-out. On a new thread, it gets a status for a pass and for
   *     a time-out, and the exception of a time-out. When an {@link IHookable} does not call the
   *     method and the call ends in time, the status does not change.
   * @param hookable the {@link IHookable} that runs the method, or {@code null}.
   * @return {@code false} when the call throws on the current thread, when it times out on a new
   *     thread, or when an {@link IHookable} does not call the method in one invocation of the
   *     call. Otherwise {@code true}. It does not tell a pass from a time-out. On the current
   *     thread, a method that returns after its time-out gives {@code true}. The status and the
   *     throwable of the result tell which.
   * @throws InterruptedException when the wait is interrupted.
   * @throws ThreadExecutionException when the method throws on a new thread.
   */
  protected static boolean invokeWithTimeout(
      IConfiguration config,
      ITestNGMethod tm,
      Object instance,
      Object[] parameterValues,
      ITestResult testResult,
      @Nullable IHookable hookable)
      throws InterruptedException, ThreadExecutionException {
    if (ThreadUtil.isTestNGThread()
        && Utils.requireTestContextOf(testResult).getCurrentXmlTest().getParallel()
            != XmlSuite.ParallelMode.TESTS) {
      // The current thread already comes from a TestNG executor. Do not make another one, or the
      // time-out of that executor is lost.
      return invokeWithTimeoutWithNoExecutor(tm, instance, parameterValues, testResult, hookable);
    } else {
      return invokeWithTimeoutWithNewExecutor(
          config, tm, instance, parameterValues, testResult, hookable);
    }
  }

  private static boolean invokeWithTimeoutWithNoExecutor(
      ITestNGMethod tm,
      Object instance,
      Object[] parameterValues,
      ITestResult testResult,
      @Nullable IHookable hookable) {

    Consumer<Throwable> failureMarker =
        t -> {
          testResult.setThrowable(t);
          testResult.setStatus(ITestResult.FAILURE);
        };

    InvokeMethodRunnable imr =
        new InvokeMethodRunnable(tm, instance, parameterValues, hookable, testResult);
    long startTime = System.currentTimeMillis();
    long realTimeOut = MethodHelper.calculateTimeOut(tm);
    boolean notTimedout = true;
    AtomicBoolean finished = new AtomicBoolean(false);
    AtomicBoolean interruptByMonitor = new AtomicBoolean(false);
    Thread monitorThread = null;
    boolean wasInvoked = false;
    try {
      Thread currentThread = Thread.currentThread();
      monitorThread =
          new Thread(
              () -> {
                try {
                  TimeUnit.MILLISECONDS.sleep(realTimeOut);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
                if (!finished.get()) {
                  interruptByMonitor.set(true);
                  imr.stop();
                  currentThread.interrupt();
                }
              });
      monitorThread.start();
      wasInvoked = imr.run();
      notTimedout = System.currentTimeMillis() <= startTime + realTimeOut;
      if (notTimedout) {
        // A hookable that did not call the method leaves the status alone, so that the caller
        // fails the test with a TestNotInvokedException (GITHUB-3788).
        if (wasInvoked) {
          testResult.setStatus(ITestResult.SUCCESS);
        }
      } else {
        failureMarker.accept(new ThreadTimeoutException(tm, realTimeOut));
      }
      return wasInvoked;
    } catch (TestNotInvokedException e) {
      failureMarker.accept(e.getCause());
      return wasInvoked;
    } catch (Exception ex) {
      Throwable e = ex.getCause();
      boolean wasTimedOut = !(notTimedout && !interruptByMonitor.get());
      if (wasTimedOut) {
        e = new ThreadTimeoutException(tm, realTimeOut, e);
      } else {
        if (e instanceof TestNGRuntimeException) {
          e = e.getCause();
        }
      }
      failureMarker.accept(e);
      return wasInvoked;
    } finally {
      finished.set(true);
      Optional.ofNullable(monitorThread).filter(Thread::isAlive).ifPresent(Thread::interrupt);
    }
  }

  private static boolean invokeWithTimeoutWithNewExecutor(
      IConfiguration configuration,
      ITestNGMethod tm,
      Object instance,
      Object[] parameterValues,
      ITestResult testResult,
      @Nullable IHookable hookable)
      throws InterruptedException, ThreadExecutionException {
    ExecutorService exec = ThreadUtil.createExecutor(configuration, 1, tm.getMethodName());
    return invokeWithTimeoutWithExecutor(exec, tm, instance, parameterValues, testResult, hookable);
  }

  private static boolean invokeWithTimeoutWithExecutor(
      ExecutorService exec,
      ITestNGMethod tm,
      Object instance,
      Object[] parameterValues,
      ITestResult testResult,
      @Nullable IHookable hookable)
      throws InterruptedException, ThreadExecutionException {
    InvokeMethodRunnable imr =
        new InvokeMethodRunnable(tm, instance, parameterValues, hookable, testResult);
    Future<Boolean> future = exec.submit(imr);
    exec.shutdown();
    long realTimeOut = MethodHelper.calculateTimeOut(tm);

    // Measure the time-out from the moment the worker thread starts to run the method, not from
    // the start of the wait. On a busy machine, the start of the thread pool and the scheduling of
    // the thread can use up the whole time-out. The wait for the start still has a limit, so that
    // TestNG does not wait forever for a thread that never starts.
    //
    // The limit for the start is the larger of the time-out and TIMEOUT_STARTUP_GRACE_MILLIS. So a
    // method with a long time-out also gets at least that long to start.
    long startupGraceMillis = Math.max(realTimeOut, TIMEOUT_STARTUP_GRACE_MILLIS);
    long startupDeadline = System.currentTimeMillis() + startupGraceMillis;
    boolean finished = false;
    while (!finished) {
      long executionStartMillis = imr.getExecutionStartMillis();
      long waitMillis;
      if (executionStartMillis < 0) {
        // The method has not started. Wait in short steps, so that TestNG sees the start soon.
        // Stop when the limit for the start runs out.
        long remainingStartup = startupDeadline - System.currentTimeMillis();
        if (remainingStartup <= 0) {
          break;
        }
        waitMillis = Math.min(remainingStartup, TIMEOUT_STARTUP_POLL_MILLIS);
      } else {
        // The method runs. It has until its start time plus the time-out.
        waitMillis = executionStartMillis + realTimeOut - System.currentTimeMillis();
        if (waitMillis <= 0) {
          break;
        }
      }
      finished = exec.awaitTermination(waitMillis, TimeUnit.MILLISECONDS);
    }

    if (!finished) {
      // A method that started and ran too long gets the usual time-out message, so that tools
      // that read it still work. Only a method that never started gets the other message,
      // because the method itself was not slow.
      ThreadTimeoutException exception =
          imr.getExecutionStartMillis() < 0
              ? new ThreadTimeoutException(buildNeverStartedMessage(tm, startupGraceMillis))
              : new ThreadTimeoutException(tm, realTimeOut);
      StackTraceElement[] realStackTrace = getRunningMethodStackTrace(exec);
      if (realStackTrace != null) {
        exception.setStackTrace(realStackTrace);
      }
      imr.stop();
      // Call shutdownNow only after reading the stack trace. The default executor interrupts the
      // thread. The method can ignore the interrupt and keep running.
      exec.shutdownNow();
      testResult.setThrowable(exception);
      testResult.setStatus(ITestResult.FAILURE);
      return false;
    } else {
      Utils.log(
          "Invoker " + Thread.currentThread().hashCode(),
          3,
          "Method " + tm.getMethodName() + " completed within the time-out " + tm.getTimeOut());
    }
    try {
      boolean flag = future.get();
      if (flag) {
        // No exception, so the method passed. A hookable that did not call the method leaves the
        // status alone, so that the caller fails the test with a TestNotInvokedException
        // (GITHUB-3788).
        testResult.setStatus(ITestResult.SUCCESS);
      }
      return flag;
    } catch (ExecutionException e) {
      // A FutureTask that fails always has a cause. The code that catches this wrapper reads the
      // cause back out.
      throw new ThreadExecutionException(Objects.requireNonNull(e.getCause()));
    }
  }

  /**
   * Returns the message of a {@link ThreadTimeoutException} for a worker thread that did not start
   * the method within the limit for the start. The cause is a busy machine or a full thread pool,
   * not a slow test method. So the message says that, and says what to change.
   */
  private static String buildNeverStartedMessage(ITestNGMethod tm, long startupGraceMillis) {
    return "Method "
        + tm.getQualifiedName()
        + "() never started executing within "
        + startupGraceMillis
        + "ms: the worker thread could not be scheduled in time. This is most likely caused by "
        + "system load or thread-pool starvation (e.g. too many parallel tests) rather than a slow "
        + "test method. Consider reducing the level of parallelism or increasing the thread-pool "
        + "size.";
  }

  private static StackTraceElement @Nullable [] getRunningMethodStackTrace(ExecutorService exec) {
    if (!(exec instanceof ThreadPoolExecutor)) {
      return null;
    }
    ThreadFactory threadFactory = ((ThreadPoolExecutor) exec).getThreadFactory();

    if (!(threadFactory instanceof TestNGThreadFactory)) {
      return null;
    }
    TestNGThreadFactory testNGThreadFactory = (TestNGThreadFactory) threadFactory;

    StackTraceElement[] stackTrace = null;
    Collection<Thread> threads = testNGThreadFactory.getRunningThreads();
    if (threads.size() == 1) {
      stackTrace = threads.iterator().next().getStackTrace();
    } else if (threads.size() > 1) {
      Utils.warn("Cannot resolve stacktrace from multiple threads");
    }
    return stackTrace;
  }

  /**
   * Runs a configuration method through an {@link IConfigurable}. The configurable decides whether
   * to call the method.
   *
   * @param instance the instance.
   * @param parameters the arguments.
   * @param configurableInstance the configurable.
   * @param thisMethod the configuration method.
   * @param testResult the result that the configurable gets.
   * @return whether the configurable called the method.
   * @throws Throwable the exception of the last call of the method, as reflection throws it,
   *     usually an {@link InvocationTargetException}. An exception from the configurable itself
   *     also goes to the caller.
   */
  protected static boolean invokeConfigurable(
      final Object instance,
      final Object[] parameters,
      final IConfigurable configurableInstance,
      final Method thisMethod,
      final ITestResult testResult)
      throws Throwable {
    return invokeConfigurable(
        instance, parameters, configurableInstance, thisMethod, testResult, null, null);
  }

  static boolean invokeConfigurable(
      final Object instance,
      final Object[] parameters,
      final IConfigurable configurableInstance,
      final Method thisMethod,
      final ITestResult testResult,
      final @Nullable ITestNGMethod testMethod,
      final @Nullable IConfiguration configuration)
      throws Throwable {
    final AtomicReference<@Nullable Throwable> error = new AtomicReference<>();
    AtomicBoolean wasCalled = new AtomicBoolean(false);

    IConfigureCallBack callback =
        new IConfigureCallBack() {
          @Override
          public void runConfigurationMethod(ITestResult tr) {
            try {
              wasCalled.set(true);
              if (testMethod == null || MethodHelper.calculateTimeOut(testMethod) <= 0) {
                invokeMethod(thisMethod, instance, parameters);
              } else {
                // Keep the reflection exception boundary that ConfigInvoker unwraps after the
                // callback.
                ExecutorService executor =
                    ThreadUtil.createExecutor(
                        Objects.requireNonNull(configuration), 1, testMethod.getMethodName());
                try {
                  invokeWithTimeoutWithExecutor(
                      executor, testMethod, instance, parameters, tr, null);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                  throw e;
                } catch (ThreadExecutionException e) {
                  Throwable failure = Objects.requireNonNull(e.getCause());
                  if (failure instanceof TestNGRuntimeException) {
                    failure = Objects.requireNonNull(failure.getCause());
                  }
                  throw new InvocationTargetException(failure);
                } finally {
                  executor.shutdownNow();
                }
                if (!tr.isSuccess()) {
                  throw new InvocationTargetException(Objects.requireNonNull(tr.getThrowable()));
                }
              }
              error.set(null);
              tr.setThrowable(null);
            } catch (Throwable t) {
              error.set(t);
              tr.setThrowable(t); // The IConfigurable can read the throwable.
            }
          }

          @Override
          public Object[] getParameters() {
            return parameters;
          }
        };
    configurableInstance.run(callback, testResult);
    Throwable thrown = error.get();
    if (thrown != null) {
      throw thrown;
    }
    return wasCalled.get();
  }
}
