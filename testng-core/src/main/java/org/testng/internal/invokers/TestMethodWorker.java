package org.testng.internal.invokers;

import static org.testng.ListenerComparator.sort;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.testng.ClassMethodMap;
import org.testng.IClassListener;
import org.testng.IMethodInstance;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.SkipException;
import org.testng.TestRunner;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.IInstanceIdentity;
import org.testng.internal.IParameterInfo;
import org.testng.internal.ITestClassConfigInfo;
import org.testng.internal.KeyAwareAutoCloseableLock;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.TestMethodComparator;
import org.testng.internal.TestMethodContainer;
import org.testng.internal.Utils;
import org.testng.internal.result.TestResult;
import org.testng.thread.IWorker;

/**
 * Runs a list of test methods, each on its instance. The worker runs on one thread. Some
 * invocations run on other threads, for example those of a method with a threadPoolSize. For each
 * method, the worker first runs the before-class methods of the instance when they have not run
 * yet. Then it runs the test method. Then it runs the after-class methods when the method is the
 * last one of the instance.
 *
 * <p>When {@code lazyInstantiationFailure} returns a failure, the worker reports the method as
 * skipped. It runs nothing else for that method.
 *
 * <p>A worker with no {@link ClassMethodMap} runs no before-class or after-class methods. {@link
 * SingleTestMethodWorker} is such a worker.
 */
public class TestMethodWorker implements IWorker<ITestNGMethod> {

  // The test methods to run, each with its instance. The same method can be in the list more than
  // once, with a different instance.
  private final List<IMethodInstance> m_methodInstances;
  private final Map<String, String> m_parameters;
  // A large @Factory suite can hold many workers at once. The worker creates the list at the first
  // result, because a worker that waits to run has
  // nothing to put in it. Only the thread that runs the worker adds to it.
  private @Nullable List<ITestResult> m_testResults;
  private final ConfigurationGroupMethods m_groupMethods;
  private final @Nullable ClassMethodMap m_classMethodMap;
  private final ITestContext m_testContext;
  private final List<IClassListener> m_listeners;
  private long currentThreadId;
  private long threadIdToRunOn = -1;
  private boolean completed = true;
  private final ITestInvoker m_testInvoker;
  private final IConfigInvoker m_configInvoker;

  private static final KeyAwareAutoCloseableLock lock = new KeyAwareAutoCloseableLock();

  /**
   * Creates a worker.
   *
   * @param testInvoker runs the test methods.
   * @param configInvoker runs the before-class and after-class methods.
   * @param testMethods the test methods to run, each with its instance.
   * @param parameters the testng.xml parameters for the class methods.
   * @param groupMethods the before-groups and after-groups configuration methods.
   * @param classMethodMap tells when the before-class and after-class methods run, or {@code null}
   *     to run none of them.
   * @param testContext the context of the {@code <test>}.
   * @param listeners the class listeners.
   */
  public TestMethodWorker(
      ITestInvoker testInvoker,
      IConfigInvoker configInvoker,
      List<IMethodInstance> testMethods,
      Map<String, String> parameters,
      ConfigurationGroupMethods groupMethods,
      @Nullable ClassMethodMap classMethodMap,
      ITestContext testContext,
      List<IClassListener> listeners) {
    this.m_testInvoker = testInvoker;
    this.m_configInvoker = configInvoker;
    m_methodInstances = testMethods;
    m_parameters = parameters;
    m_groupMethods = groupMethods;
    m_classMethodMap = classMethodMap;
    m_testContext = testContext;
    m_listeners = listeners;
  }

  /**
   * Returns the largest time-out of the test methods of this worker.
   *
   * @return the time-out in milliseconds, or 0 when no method has one.
   */
  @Override
  public long getTimeOut() {
    long result = 0;
    for (IMethodInstance mi : m_methodInstances) {
      ITestNGMethod tm = mi.getMethod();
      if (tm.getTimeOut() > result) {
        result = tm.getTimeOut();
      }
    }

    return result;
  }

  @Override
  public String toString() {
    StringBuilder result =
        new StringBuilder(
            "[Worker thread:"
                + Thread.currentThread().threadId()
                + " priority:"
                + getPriority()
                + " ");

    for (IMethodInstance m : m_methodInstances) {
      result.append(m.getMethod()).append(" ");
    }
    result.append("]");

    return result.toString();
  }

  /**
   * Runs the test methods of this worker. When thread affinity is on, and the worker must run on
   * another thread, it runs nothing, and {@link #completed()} returns {@code false}.
   */
  @Override
  public void run() {
    this.currentThreadId = Thread.currentThread().threadId();
    if (RuntimeBehavior.enforceThreadAffinity()
        && doesTaskHavePreRequisites()
        && currentThreadId != threadIdToRunOn) {
      completed = false;
      return;
    }

    for (IMethodInstance testMethodInstance : m_methodInstances) {
      if (m_testContext instanceof TestRunner && ((TestRunner) m_testContext).resultsFrozen()) {
        // The time-out already reported the methods that remain as not started. See GITHUB-3787.
        return;
      }
      ITestNGMethod testMethod = testMethodInstance.getMethod();
      ITestClass testClassOfMethod = Utils.requireTestClassOf(testMethod);
      Object key = IInstanceIdentity.getInstanceId(testMethod);

      // TestNG creates a lazy @Factory instance here. So a failure of the constructor affects only
      // the methods of this instance. TestNG reports the method as skipped, with the exception of
      // the constructor, and does not stop the run. The other instances of the factory still run.
      testMethodInstance.getInstance();
      Throwable instantiationFailure = lazyInstantiationFailure(testMethodInstance);
      if (instantiationFailure != null) {
        reportSkipped(testMethod, instantiationFailure);
        continue;
      }

      if (canInvokeBeforeClassMethods()) {
        try (KeyAwareAutoCloseableLock.AutoReleasable ignored = lock.lockForObject(key)) {
          invokeBeforeClassMethods(testClassOfMethod, testMethodInstance);
        }
      }

      // Run the test method.
      try {
        invokeTestMethods(testMethod, testMethod.getInstance());
      } finally {
        try (KeyAwareAutoCloseableLock.AutoReleasable ignored = lock.lockForObject(key)) {
          invokeAfterClassMethods(testClassOfMethod, testMethodInstance);
        }
      }
    }
  }

  /**
   * Reports each test method of this worker as skipped, because the worker never runs. For example,
   * the executor service rejected the worker. The result of each method has {@code cause} as its
   * throwable. A method that depends on one of these methods then sees a skipped upstream method,
   * and TestNG skips it too.
   *
   * <p>Each method gets its result as a test that a dependency skips: {@code onTestStart} sees it
   * with the status STARTED, then it is recorded as skipped, then {@code onTestSkipped} sees it.
   * Then the method leaves its groups and its class, so that their after-groups and after-class
   * methods run when they are due. A listener that throws does not stop the other calls. The first
   * exception is thrown at the end.
   *
   * <p>The caller must not hold a lock that a worker needs: this method runs listeners and
   * configuration methods. It does not wait for the lock of the instance, which a before-class
   * method of another worker can hold, unless the method is the last of its instance.
   *
   * @param cause the reason why the worker never runs.
   */
  public void reportNotStarted(Throwable cause) {
    long start = System.currentTimeMillis();
    @Nullable ITestResult previous = Reporter.getCurrentTestResult();
    ListenerFailures failures = new ListenerFailures();
    List<ITestResult> results = new ArrayList<>();
    for (IMethodInstance testMethodInstance : m_methodInstances) {
      ITestNGMethod testMethod = testMethodInstance.getMethod();
      // A lazy @Factory instance that does not exist yet is not read: that would run its
      // constructor for a method that never runs.
      ITestResult result =
          isInstanceMissing(testMethod)
              ? TestResult.newResultOfUnstarted(testMethod, m_testContext, cause)
              : TestResult.newEndTimeAwareTestResult(testMethod, m_testContext, cause, start);
      // The result is recorded only once it is skipped, so no reader sees it with another status.
      result.setStatus(ITestResult.STARTED);
      failures.run(() -> notifyStart(result));
      result.setStatus(ITestResult.SKIP);
      Reporter.setCurrentTestResult(result);
      m_testInvoker.getNotifier().addSkippedTest(testMethod, result);
      testResults().add(result);
      results.add(result);
    }
    for (ITestResult result : results) {
      failures.run(
          () ->
              m_testInvoker.invokeListenersForSkippedTestResult(
                  result, new InvokedMethod(start, result)));
    }
    for (IMethodInstance testMethodInstance : m_methodInstances) {
      ITestNGMethod testMethod = testMethodInstance.getMethod();
      failures.run(() -> retireFromGroups(testMethod, testMethodInstance));
      failures.run(() -> retireFromClass(testMethod, testMethodInstance));
    }
    // The thread that reports the worker is not the thread of a test method. Give it back the
    // result that it had.
    Reporter.setCurrentTestResult(previous);
    failures.rethrow();
  }

  /**
   * Removes the method from its groups, whatever its invocation count, and runs the after-groups
   * methods that are then due, as {@link IConfigInvoker#invokeAfterGroupsConfigurations} does for a
   * method that ran. See {@link ConfigurationGroupMethods#retireNotStarted}.
   */
  private void retireFromGroups(ITestNGMethod testMethod, IMethodInstance testMethodInstance) {
    List<ITestNGMethod> due = m_groupMethods.retireNotStarted(testMethod);
    if (due.isEmpty()) {
      return;
    }
    Set<String> groups = new HashSet<>();
    due.forEach(method -> groups.addAll(Arrays.asList(method.getGroups())));
    ITestNGMethod[] afterGroups =
        due.stream()
            .filter(m -> m.hasBeforeGroupsConfiguration() || m.hasAfterGroupsConfiguration())
            .toArray(ITestNGMethod[]::new);
    try {
      // Do not pass the test class: an after-groups method can be in another class.
      ConfigMethodArguments arguments =
          new ConfigMethodArguments.Builder()
              .usingConfigMethodsAs(afterGroups)
              .forSuite(m_testContext.getSuite().getXmlSuite())
              .usingParameters(testMethod.findMethodParameters(m_testContext.getCurrentXmlTest()))
              // As for a method that ran, the after-groups methods of its class run on its
              // instance. A lazy @Factory instance that does not exist yet is not created for this:
              // each method then runs on its own instance.
              .usingInstance(
                  isInstanceMissing(testMethod) ? null : testMethodInstance.getInstance())
              .forTestMethod(testMethod)
              .build();
      m_configInvoker.invokeConfigurations(arguments);
    } finally {
      m_groupMethods.removeAfterGroups(groups);
    }
  }

  private void retireFromClass(ITestNGMethod testMethod, IMethodInstance testMethodInstance) {
    if (m_classMethodMap == null) {
      return;
    }
    // The removal is atomic, so it needs no lock. Taking the lock of the instance here would wait
    // for a before-class method of another worker, which can wait for a worker still to be
    // submitted.
    if (!m_classMethodMap.removeAndCheckIfLast(testMethod, null)) {
      return;
    }
    // The before-class methods of a lazy instance that does not exist did not run.
    if (isInstanceMissing(testMethod)) {
      return;
    }
    ITestClass testClass = Utils.requireTestClassOf(testMethod);
    Set<Object> beforeClassInstances =
        m_classMethodMap.getInvokedBeforeClassMethods().get(testClass);
    if (beforeClassInstances == null
        || !beforeClassInstances.contains(testMethodInstance.getInstance())) {
      return;
    }
    // This was the last method of the instance, so no other worker of the instance is left. The
    // lock still keeps the after-class methods apart from the end of the worker before.
    Object key = IInstanceIdentity.getInstanceId(testMethod);
    try (KeyAwareAutoCloseableLock.AutoReleasable ignored = lock.lockForObject(key)) {
      runAfterClassMethods(testClass, testMethodInstance);
    }
  }

  private static boolean isInstanceMissing(ITestNGMethod testMethod) {
    return testMethod instanceof BaseTestMethod
        && !((BaseTestMethod) testMethod).isInstanceInstantiated();
  }

  /** Calls {@code onTestStart}, as {@link ITestInvoker#registerSkippedTestResult} does. */
  private void notifyStart(ITestResult result) {
    try {
      m_testInvoker.runTestResultListener(result);
    } catch (SkipException skippedByListener) {
      // The method does not run in any case. See TestInvoker.registerSkippedTestResult.
    }
  }

  /**
   * Keeps the first exception of a listener and adds the others to it as suppressed exceptions, so
   * that each call runs. {@link #rethrow()} then throws the first exception.
   */
  private static final class ListenerFailures {

    private @Nullable Throwable first;

    // The identity check is on purpose: an exception cannot suppress itself.
    @SuppressWarnings("ReferenceEquality")
    void run(Runnable call) {
      try {
        call.run();
      } catch (RuntimeException | AssertionError failure) {
        if (first == null) {
          first = failure;
        } else if (first != failure) {
          // A listener can throw the same exception twice.
          first.addSuppressed(failure);
        }
      }
    }

    void rethrow() {
      if (first instanceof RuntimeException) {
        throw (RuntimeException) first;
      }
      if (first instanceof AssertionError) {
        throw (AssertionError) first;
      }
    }
  }

  private void reportSkipped(ITestNGMethod testMethod, Throwable cause) {
    long start = System.currentTimeMillis();
    ITestResult result = m_testInvoker.registerSkippedTestResult(testMethod, start, cause);
    m_testInvoker.getNotifier().addSkippedTest(testMethod, result);
    m_testInvoker.invokeListenersForSkippedTestResult(result, new InvokedMethod(start, result));
    testResults().add(result);
  }

  private boolean doesTaskHavePreRequisites() {
    return threadIdToRunOn != -1;
  }

  /**
   * Runs each invocation of a test method on an instance, and keeps the results.
   *
   * @param tm the test method.
   * @param instance the test instance.
   */
  protected void invokeTestMethods(ITestNGMethod tm, @Nullable Object instance) {
    List<ITestResult> testResults =
        m_testInvoker.invokeTestMethods(tm, m_groupMethods, instance, m_testContext);

    if (testResults != null && !testResults.isEmpty()) {
      testResults().addAll(testResults);
    }
  }

  private boolean canInvokeBeforeClassMethods() {
    return m_classMethodMap != null;
  }

  /**
   * Runs the before-class methods of the instance, when they have not run for it yet. Before them,
   * it calls {@link IClassListener#onBeforeClass} of each class listener.
   *
   * @param testClass the class of the test method.
   * @param mi the test method and its instance.
   */
  protected void invokeBeforeClassMethods(ITestClass testClass, IMethodInstance mi) {
    // run() calls this method only when canInvokeBeforeClassMethods() is true.
    Map<ITestClass, Set<Object>> invokedBeforeClassMethods =
        Objects.requireNonNull(m_classMethodMap).getInvokedBeforeClassMethods();
    // Two @Factory instances that are equal each run their own before-class methods. See
    // newInstanceSet().
    Set<Object> instances =
        invokedBeforeClassMethods.computeIfAbsent(testClass, key -> newInstanceSet());
    Object instance = mi.getInstance();
    if (!instances.contains(instance)) {
      instances.add(instance);
      List<IClassListener> original =
          sort(m_listeners, m_configInvoker.getConfiguration().getListenerComparator());
      for (IClassListener listener : original) {
        listener.onBeforeClass(testClass);
      }
      ConfigMethodArguments attributes =
          new ConfigMethodArguments.Builder()
              .forTestClass(testClass)
              .usingConfigMethodsAs(
                  ((ITestClassConfigInfo) testClass)
                      .getInstanceBeforeClassMethods(instanceIdOf(mi)))
              .forSuite(m_testContext.getSuite().getXmlSuite())
              .usingParameters(m_parameters)
              .usingInstance(instance)
              .build();
      m_configInvoker.invokeConfigurations(attributes);
    }
  }

  /**
   * Runs the after-class methods of the instance, when this test method is the last one of the
   * instance. It also calls {@link IClassListener#onAfterClass} of each class listener. {@link
   * RuntimeBehavior#useSymmetricListenerExecution()} decides which runs first.
   *
   * @param testClass the class of the test method.
   * @param mi the test method and its instance.
   */
  protected void invokeAfterClassMethods(ITestClass testClass, IMethodInstance mi) {
    // A worker with no class method map runs no class methods. A SingleTestMethodWorker runs one
    // invocation of a method with a threadPoolSize, and the worker of that method runs them.
    if (m_classMethodMap == null) {
      return;
    }

    // Run the after-class methods only when this test method is the last one of the instance.
    if (!m_classMethodMap.removeAndCheckIfLast(mi.getMethod(), mi.getInstance())) {
      return;
    }

    runAfterClassMethods(testClass, mi);
  }

  private void runAfterClassMethods(ITestClass testClass, IMethodInstance mi) {
    // Record the instance for code outside TestNG. The worker does not check this map before it
    // runs the @AfterClass methods, so a change to the map cannot stop them.
    Set<Object> afterClassInstances =
        Objects.requireNonNull(m_classMethodMap)
            .getInvokedAfterClassMethods()
            .computeIfAbsent(testClass, key -> newInstanceSet());
    try {
      afterClassInstances.add(mi.getInstance());
    } catch (UnsupportedOperationException ignored) {
      // Code outside TestNG put a set here that does not support add, such as an unmodifiable
      // set. The record is only for that code, so skip it and still run the @AfterClass methods.
    }

    if (RuntimeBehavior.useSymmetricListenerExecution()) {
      invokeAfterClassConfigurations(testClass, mi);
      invokeListenersOnAfterClass(testClass, m_listeners);
    } else {
      invokeListenersOnAfterClass(testClass, m_listeners);
      invokeAfterClassConfigurations(testClass, mi);
    }
  }

  private void invokeAfterClassConfigurations(ITestClass testClass, IMethodInstance mi) {
    ConfigMethodArguments attributes =
        new ConfigMethodArguments.Builder()
            .forTestClass(testClass)
            .forSuite(m_testContext.getSuite().getXmlSuite())
            .usingParameters(m_parameters)
            .usingInstance(mi.getInstance())
            .usingConfigMethodsAs(
                ((ITestClassConfigInfo) testClass).getInstanceAfterClassMethods(instanceIdOf(mi)))
            .build();
    m_configInvoker.invokeConfigurations(attributes);
  }

  // A set for the before-class or after-class map of ClassMethodMap. It compares the test instances
  // by identity, not with equals: two @Factory instances can be equal and still be two instances.
  // It is synchronized, because there is one lock for each instance. So the workers of other
  // instances can add to the same set at the same time.
  private static Set<Object> newInstanceSet() {
    return Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
  }

  /**
   * @return the id of the instance of the method, or {@code null} when the method is not an {@link
   *     IInstanceIdentity}.
   */
  private static @Nullable UUID instanceIdOf(IMethodInstance mi) {
    ITestNGMethod method = mi.getMethod();
    return method instanceof IInstanceIdentity
        ? ((IInstanceIdentity) method).getInstanceId()
        : null;
  }

  /**
   * @return what the constructor threw when TestNG created the lazy instance of the method, or
   *     {@code null}. It is {@code null} when the instance is not lazy, when the constructor did
   *     not throw, when no factory created the instance, and when the method is not a {@link
   *     BaseTestMethod}.
   */
  private static @Nullable Throwable lazyInstantiationFailure(IMethodInstance mi) {
    // This is a detail of lazy instances. So read it from the internal factory data, not from the
    // public IFactoryInstance of the method.
    ITestNGMethod method = mi.getMethod();
    IParameterInfo info =
        method instanceof BaseTestMethod
            ? ((BaseTestMethod) method).getFactoryParameterInfo()
            : null;
    return info == null ? null : info.getInstantiationFailure();
  }

  private void invokeListenersOnAfterClass(ITestClass testClass, List<IClassListener> listeners) {
    List<IClassListener> original =
        sort(listeners, m_configInvoker.getConfiguration().getListenerComparator());
    for (IClassListener listener : original) {
      listener.onAfterClass(testClass);
    }
  }

  /**
   * Returns the index of a test method in an array. It compares by identity.
   *
   * @return the index, or -1 when the array does not hold the method.
   */
  // This compares by identity on purpose. Nothing in TestNG calls this method, and the subclass
  // SingleTestMethodWorker does not either. With equals, it would return another index for two
  // equal methods, and no code here could check that. It is protected, and the OSGi bundle exports
  // the package. So removing it needs a separate decision.
  @SuppressWarnings("ReferenceEquality")
  protected int indexOf(ITestNGMethod tm, ITestNGMethod[] allTestMethods) {
    for (int i = 0; i < allTestMethods.length; i++) {
      if (allTestMethods[i] == tm) {
        return i;
      }
    }
    return -1;
  }

  /**
   * Returns the results of the test methods of this worker.
   *
   * @return the results, or an empty list when there is none yet.
   */
  public List<ITestResult> getTestResults() {
    return m_testResults == null ? Collections.emptyList() : m_testResults;
  }

  private List<ITestResult> testResults() {
    if (m_testResults == null) {
      m_testResults = new ArrayList<>();
    }
    return m_testResults;
  }

  @Override
  public List<ITestNGMethod> getTasks() {
    List<ITestNGMethod> result = new ArrayList<>();
    for (IMethodInstance m : m_methodInstances) {
      result.add(m.getMethod());
    }
    return result;
  }

  @Override
  public int compareTo(IWorker<ITestNGMethod> other) {
    if (m_methodInstances.isEmpty()) {
      return 0;
    }
    List<ITestNGMethod> otherTasks = other.getTasks();
    if (otherTasks.isEmpty()) {
      return 0;
    }
    return TestMethodComparator.compareStatic(
        m_methodInstances.get(0).getMethod(), otherTasks.get(0));
  }

  /**
   * Returns the priority of the first test method of this worker.
   *
   * @return the priority, or 0 when the worker has no method.
   */
  @Override
  public int getPriority() {
    return !m_methodInstances.isEmpty() ? m_methodInstances.get(0).getMethod().getPriority() : 0;
  }

  @Override
  public long getCurrentThreadId() {
    return currentThreadId;
  }

  @Override
  public void setThreadIdToRunOn(long threadIdToRunOn) {
    this.threadIdToRunOn = threadIdToRunOn;
  }

  @Override
  public boolean completed() {
    return this.completed;
  }
}

/**
 * A {@link TestMethodWorker} for one invocation of a method with a threadPoolSize. It runs no class
 * methods and no group methods.
 */
class SingleTestMethodWorker extends TestMethodWorker {
  private static final ConfigurationGroupMethods EMPTY_GROUP_METHODS =
      new ConfigurationGroupMethods(
          new TestMethodContainer(() -> new ITestNGMethod[0]), new HashMap<>(), new HashMap<>());

  /** Creates a worker for one method instance. */
  public SingleTestMethodWorker(
      TestInvoker testInvoker,
      ConfigInvoker configInvoker,
      IMethodInstance testMethod,
      Map<String, String> parameters,
      ITestContext testContext,
      List<IClassListener> listeners) {
    super(
        testInvoker,
        configInvoker,
        Collections.singletonList(testMethod),
        parameters,
        EMPTY_GROUP_METHODS,
        null,
        testContext,
        listeners);
  }
}
