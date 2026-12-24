package org.testng.internal.invokers;

import static org.testng.internal.invokers.InvokedMethodListenerMethod.AFTER_INVOCATION;
import static org.testng.internal.invokers.InvokedMethodListenerMethod.BEFORE_INVOCATION;
import static org.testng.internal.invokers.Invoker.CAN_RUN_FROM_CLASS;
import static org.testng.internal.invokers.ParameterHandler.ParameterBag;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.DataProviderHolder;
import org.testng.EmptyDataProviderBehavior;
import org.testng.IClassListener;
import org.testng.IDataProviderListener;
import org.testng.IDataProviderMethod;
import org.testng.IHookable;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.IParameterResolver;
import org.testng.IRetryAnalyzer;
import org.testng.ISuite;
import org.testng.ISuiteRunnerListener;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.SkipException;
import org.testng.SuiteRunState;
import org.testng.SuiteRunner;
import org.testng.TestException;
import org.testng.TestNGException;
import org.testng.TestNotInvokedException;
import org.testng.TestRunner;
import org.testng.annotations.ITestAnnotation;
import org.testng.collections.CollectionUtils;
import org.testng.internal.AutoCloseableLock;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.IConfiguration;
import org.testng.internal.IObject;
import org.testng.internal.IParameterInfo;
import org.testng.internal.ITestResultNotifier;
import org.testng.internal.ListenerOrderDeterminer;
import org.testng.internal.MethodGroupsHelper;
import org.testng.internal.MethodHelper;
import org.testng.internal.MethodInstance;
import org.testng.internal.ParameterResolverHolder;
import org.testng.internal.Parameters;
import org.testng.internal.RegexpExpectedExceptionsHolder;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.TestListenerHelper;
import org.testng.internal.TestResult;
import org.testng.internal.Utils;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.invokers.InvokeMethodRunnable.TestNGRuntimeException;
import org.testng.internal.thread.ExecutionOutcome;
import org.testng.internal.thread.ThreadExecutionException;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.internal.thread.ThreadUtil;
import org.testng.log4testng.Logger;
import org.testng.thread.IWorker;
import org.testng.xml.XmlSuite;

/**
 * The default {@link ITestInvoker}. It checks the dependencies of a test method, gets its
 * parameters, runs each invocation with the configuration methods around it, retries failures, and
 * reports the results.
 */
class TestInvoker extends BaseInvoker implements ITestInvoker {

  private final ConfigInvoker invoker;
  private final DataProviderHolder holder;
  private final ParameterResolverHolder parameterResolverHolder;
  private final List<IClassListener> m_classListeners;
  private final boolean m_skipFailedInvocationCounts;

  /**
   * The failures that the invocations of a method with a threadPoolSize share. The key is the clone
   * that each invocation runs as. The clones of a method are equal to one another, so the map
   * compares them by identity.
   */
  private final Map<ITestNGMethod, PooledFailures> m_pooledFailures =
      Collections.synchronizedMap(new IdentityHashMap<>());

  /**
   * Creates the test invoker of a {@code <test>}.
   *
   * @param m_notifier the object that records the results of the {@code <test>}.
   * @param m_testContext the context of the {@code <test>}.
   * @param m_suiteState the record of whether a {@code @BeforeSuite} or {@code @AfterSuite} method
   *     failed or was skipped.
   * @param m_configuration the configuration of the run.
   * @param m_invokedMethodListeners the {@link IInvokedMethodListener} listeners to run around each
   *     invocation.
   * @param holder the data provider listeners and interceptors.
   * @param parameterResolverHolder the parameter resolvers.
   * @param m_classListeners the class listeners, for the workers of a method with a threadPoolSize.
   * @param m_skipFailedInvocationCounts the skipFailedInvocationCounts setting. {@link
   *     ITestInvoker#cancelRemainingInvocations} reads it.
   * @param invoker runs the configuration methods.
   * @param suiteRunner the suite runner. It gets a call before and after each invocation that runs
   *     the listeners.
   */
  public TestInvoker(
      ITestResultNotifier m_notifier,
      ITestContext m_testContext,
      SuiteRunState m_suiteState,
      IConfiguration m_configuration,
      Collection<IInvokedMethodListener> m_invokedMethodListeners,
      DataProviderHolder holder,
      ParameterResolverHolder parameterResolverHolder,
      List<IClassListener> m_classListeners,
      boolean m_skipFailedInvocationCounts,
      ConfigInvoker invoker,
      ISuiteRunnerListener suiteRunner) {
    super(
        m_notifier,
        m_invokedMethodListeners,
        m_testContext,
        m_suiteState,
        m_configuration,
        suiteRunner);
    this.holder = holder;
    this.parameterResolverHolder = parameterResolverHolder;
    this.m_classListeners = m_classListeners;
    this.m_skipFailedInvocationCounts = m_skipFailedInvocationCounts;
    this.invoker = invoker;
  }

  @Override
  public ITestResultNotifier getNotifier() {
    return m_notifier;
  }

  @Override
  public List<ITestResult> invokeTestMethods(
      ITestNGMethod testMethod,
      ConfigurationGroupMethods groupMethods,
      @Nullable Object instance,
      ITestContext context) {
    // This can be a fault when a parent class declares the test method.
    if (testMethod.getTestClass() == null) {
      throw new IllegalArgumentException(
          "COULDN'T FIND TESTCLASS FOR " + testMethod.getRealClass());
    }

    if (!MethodHelper.isEnabled(
        testMethod.getConstructorOrMethod().requireMethod(), annotationFinder())) {
      // A method that is not enabled does not run.
      return Collections.emptyList();
    }

    // A pooled invocation that has not started yet is skipped once the failures of the pool
    // exceed the number that the successPercentage allows, when skipFailedInvocations applies.
    // A failure within the successPercentage is tolerated, so it does not skip the invocations
    // that have not started. Each invocation runs as a clone whose invocationCount is 1, so
    // cancelRemainingInvocations has nothing left to cancel for it. A data-driven method is left
    // alone: each clone runs every row, and a failure of one row must not skip the other rows of
    // the clones that have not started.
    PooledFailures pooled = m_pooledFailures.get(testMethod);
    if (pooled != null
        && pooled.count.get() > pooled.failuresAllowed(testMethod)
        && !isDataDriven(testMethod)
        && (m_skipFailedInvocationCounts || testMethod.skipFailedInvocations())) {
      ITestResult result = registerSkippedTestResult(testMethod, System.currentTimeMillis(), null);
      m_notifier.addSkippedTest(testMethod, result);
      invokeListenersForSkippedTestResult(
          result, new InvokedMethod(System.currentTimeMillis(), result));
      testMethod.incrementCurrentInvocationCount();
      return Collections.singletonList(result);
    }

    Map<String, String> parameters = testMethod.findMethodParameters(context.getCurrentXmlTest());
    // The dependencies have run by now, or TestNG skips the method. So the invocation count does
    // not affect this check.
    String okToProceed = checkDependencies(testMethod);

    if (okToProceed != null) {
      // The dependencies do not let the method run, so TestNG skips it.
      List<ITestResult> results = new ArrayList<>();
      Consumer<ITestResult> resultProcessor =
          result -> {
            m_notifier.addSkippedTest(testMethod, result);
            InvokedMethod invokedMethod = new InvokedMethod(System.currentTimeMillis(), result);
            invokeListenersForSkippedTestResult(result, invokedMethod);
          };
      boolean reportAllDataDrivenTestsAsSkipped =
          m_configuration.getReportAllDataDrivenTestsAsSkipped();
      if (reportAllDataDrivenTestsAsSkipped && testMethod.isDataDriven()) {
        ParameterHandler handler =
            new ParameterHandler(
                m_configuration.getObjectFactory(),
                annotationFinder(),
                buildDataProviderHolder(),
                getParameterResolvers(),
                1);

        ParameterBag bag =
            handler.createParameters(
                testMethod, new HashMap<>(), new HashMap<>(), context, instance);
        if (bag.parameterHolder != null) {
          ParameterHolder parameterHolder = bag.parameterHolder;
          // Read once. The getter sorts the resolvers, and each row would sort them again.
          Collection<IParameterResolver> resolvers = getParameterResolvers();
          try {
            // The loop is in the try, so the holder is closed when the iterator throws.
            boolean reportedRow = false;
            for (Object @Nullable [] next :
                CollectionUtils.asIterable(parameterHolder.parameters)) {
              if (next == null) {
                // The indices leave out this row.
                continue;
              }
              // The row is reported, not run. So TestNG asks the resolvers which parameters they
              // own, but does not resolve those parameters. Otherwise a resolver that opens
              // something would open one for each row, and nothing would close them.
              Object[] parameterValues =
                  Parameters.parametersForReporting(next, testMethod, context, resolvers);
              ITestResult result =
                  registerSkippedTestResult(
                      testMethod,
                      System.currentTimeMillis(),
                      new Throwable(okToProceed),
                      parameterValues);
              resultProcessor.accept(result);
              results.add(result);
              reportedRow = true;
            }
            // No row to report. The data provider returned none, or the indices leave out each
            // row. Both get the one skipped result of an empty data provider.
            if (!reportedRow
                && m_configuration.getEmptyDataProviderBehavior()
                    == EmptyDataProviderBehavior.SKIP) {
              ITestResult result =
                  registerSkippedTestResult(
                      testMethod, System.currentTimeMillis(), new Throwable(okToProceed));
              resultProcessor.accept(result);
              results.add(result);
            }
          } finally {
            parameterHolder.close();
          }
        } else {
          ITestResult result =
              registerSkippedTestResult(
                  testMethod, System.currentTimeMillis(), new Throwable(okToProceed));
          resultProcessor.accept(result);
          results.add(result);
        }
      } else {
        ITestResult result =
            registerSkippedTestResult(
                testMethod, System.currentTimeMillis(), new Throwable(okToProceed));
        resultProcessor.accept(result);
        results.add(result);
      }
      testMethod.incrementCurrentInvocationCount();
      GroupConfigMethodArguments args =
          new GroupConfigMethodArguments.Builder()
              .forTestMethod(testMethod)
              .withGroupConfigMethods(groupMethods)
              .forInstance(instance)
              .withParameters(parameters)
              .build();
      this.invoker.invokeAfterGroupsConfigurations(args);
      return Collections.unmodifiableList(results);
    }

    // With invocationCount > 1 and threadPoolSize > 1, run the invocations on a thread pool.
    if (testMethod.getInvocationCount() > 1 && testMethod.getThreadPoolSize() > 1) {
      return invokePooledTestMethods(testMethod, parameters, groupMethods, context);
    }

    long timeOutInvocationCount = testMethod.getInvocationTimeOut();
    // FIXME: check that this condition is correct.
    boolean onlyOne = testMethod.getThreadPoolSize() > 1 || timeOutInvocationCount > 0;

    ITestClass testClass = testMethod.getTestClass();
    UUID instanceId = TestNgMethodUtils.configInstanceId(testMethod);
    ITestNGMethod[] beforeMethods =
        TestNgMethodUtils.filterBeforeTestMethods(
            instance, testClass, CAN_RUN_FROM_CLASS, instanceId);
    ITestNGMethod[] afterMethods =
        TestNgMethodUtils.filterAfterTestMethods(
            instance, testClass, CAN_RUN_FROM_CLASS, instanceId);
    int invocationCount = onlyOne ? 1 : testMethod.getInvocationCount();

    TestMethodArguments arguments =
        new TestMethodArguments.Builder()
            .usingInstance(instance)
            .forTestMethod(testMethod)
            .withParameters(parameters)
            .forTestClass(testClass)
            .usingBeforeMethods(beforeMethods)
            .usingAfterMethods(afterMethods)
            .usingGroupMethods(groupMethods)
            .build();
    MethodInvocationAgent agent = new MethodInvocationAgent(arguments, this, context);
    while (invocationCount-- > 0) {
      invocationCount = agent.invoke(invocationCount);
    }

    List<ITestResult> results = agent.getResult();
    if (results.isEmpty()
        && TestNgMethodUtils.sawEmptyDataProvider(testMethod)
        // For a pooled invocation, invokePooledTestMethods reports this once, for the pool.
        && !TestNgMethodUtils.isPooledInvocationClone(testMethod)
        && m_configuration.getEmptyDataProviderBehavior() == EmptyDataProviderBehavior.SKIP) {
      return Collections.singletonList(
          reportEmptyDataProvider(testMethod, context, System.currentTimeMillis()));
    }
    return results;
  }

  /**
   * Runs one invocation of a test method.
   *
   * <p>It calls the method through an {@code IHookable} when there is one, and directly, by
   * reflection, when there is not. When the method has a time-out, it makes that call through
   * {@code MethodInvocationHelper.invokeWithTimeout}. In dry-run mode, it does not call the method.
   *
   * <p>It also runs the before-groups, before-method, after-method and after-groups methods of the
   * invocation, when they apply.
   */
  @Override
  public ITestResult invokeTestMethod(
      TestMethodArguments arguments, XmlSuite suite, FailureContext failureContext) {
    // Record the current thread on the method.
    arguments.getTestMethod().setId(ThreadUtil.currentThreadInfo());

    return invokeMethod(arguments, suite, failureContext);
  }

  @Override
  public FailureContext retryFailed(
      TestMethodArguments arguments,
      List<ITestResult> result,
      int failureCount,
      ITestContext testContext) {
    FailureContext failure = new FailureContext();
    failure.count.set(failureCount);
    // Read once. The getter sorts the resolvers, and each attempt would sort them again.
    Collection<IParameterResolver> resolvers = getParameterResolvers();
    // The result of a retry that did not call the method, because TestNG could not build its row
    // again.
    @Nullable ITestResult uninvoked = null;
    do {
      failure.instances = new ArrayList<>();
      boolean cacheData =
          Optional.ofNullable(arguments.getTestMethod().getDataProviderMethod())
              .map(IDataProviderMethod::cacheDataForTestRetries)
              .orElse(true);
      Object[] parameterValues = arguments.getParameterValues();
      // True when the arguments of this attempt already went through the matcher, and so through
      // the resolvers. Each other path uses an array that exists, and must resolve the parameters
      // that a resolver owns again. A retry is an invocation of its own.
      boolean rebuilt = false;
      // True when this attempt already has its result, because TestNG could not build the row
      // again. Then there is nothing to call.
      boolean reported = false;
      if (!cacheData) {
        Map<String, String> allParameters = new HashMap<>();
        int verbose = testContext.getCurrentXmlTest().getVerbose();
        ParameterHandler handler =
            new ParameterHandler(
                m_configuration.getObjectFactory(),
                annotationFinder(),
                this.holder,
                resolvers,
                verbose);

        // Ask the data provider again, but do not change how the method checks for rows that are
        // left. That check must read the rows that the runner iterates, not the rows of this call.
        // The workers of parallel rows share the check.
        ParameterBag bag =
            handler.createParametersForRetry(
                arguments.getTestMethod(), arguments.getParameters(), allParameters, testContext);
        if (bag.hasErrors()) {
          // TestNG could not build the row again, for example when the data provider answers only
          // once. That is the result of this retry. TestNG reports it as it would report the
          // first attempt. If the loop ended with no result, a failed method would show as
          // skipped.
          ITestResult tr = classifyParameterFailure(bag);
          reportUninvoked(arguments.getTestMethod(), tr);
          result.add(tr);
          reported = true;
          uninvoked = tr;
        }
        if (!reported && bag.parameterHolder != null) {
          try {
            Iterator<Object @Nullable []> it = bag.parameterHolder.parameters;
            int targetIndex = arguments.getParametersIndex();
            for (int i = 0; ; i++) {
              Object @Nullable [] current;
              try {
                if (!it.hasNext()) {
                  break;
                }
                current = it.next();
              } catch (Throwable providerFailed) {
                // The data provider fails while TestNG reads its rows again. That failure is the
                // result of this retry. The same is true when it fails before it returns its rows.
                ITestResult tr =
                    classifyParameterFailure(
                        handler.failedParameters(
                            arguments.getTestMethod(), testContext, providerFailed));
                reportUninvoked(arguments.getTestMethod(), tr);
                result.add(tr);
                reported = true;
                uninvoked = tr;
                break;
              }
              if (i == targetIndex) {
                // An interceptor that drops or reorders rows can put an excluded row at the
                // target index. Then use the values that the retry came with, and do not fail it.
                if (current != null) {
                  // A row from the data provider has only the parameters that the provider gives.
                  // It must go through the matcher again. Otherwise the values that TestNG adds
                  // itself, such as a native injection or a resolved parameter, are lost. Then
                  // the retry calls the method with the wrong number of arguments.
                  try {
                    parameterValues =
                        Parameters.injectParameters(
                            current, arguments.getTestMethod(), testContext, resolvers);
                  } catch (TestNGException rowDoesNotFit) {
                    // The row that TestNG read again does not fit the method. This fails the
                    // retry, and the result holds the row. The other rows still run.
                    ITestResult tr =
                        resultForRowThatDoesNotFit(
                            arguments.getTestMethod(), current, rowDoesNotFit);
                    reportUninvoked(arguments.getTestMethod(), tr);
                    result.add(tr);
                    reported = true;
                    uninvoked = tr;
                  }
                  rebuilt = true;
                }
                break;
              }
            }
          } finally {
            bag.parameterHolder.close();
          }
        }
      }
      if (reported) {
        break;
      }
      if (!rebuilt && parameterValues != null) {
        // Use the row again, but resolve it again. Only the parameters that a resolver owns
        // change.
        try {
          parameterValues =
              Parameters.resolveAgain(
                  parameterValues, arguments.getTestMethod(), testContext, resolvers);
        } catch (TestNGException resolverFailed) {
          // A resolver that throws on the retry fails this retry, and the result holds the
          // arguments of the attempt. The other rows still run.
          ITestResult tr =
              resultForRowThatDoesNotFit(
                  arguments.getTestMethod(), parameterValues, resolverFailed);
          reportUninvoked(arguments.getTestMethod(), tr);
          result.add(tr);
          uninvoked = tr;
          break;
        }
      }
      TestMethodArguments tma =
          new TestMethodArguments.Builder()
              .usingArguments(arguments)
              .withParameterValues(parameterValues)
              .withParameters(arguments.getParameters())
              .build();

      // A failure that the earlier attempt recorded, such as a failure of its teardown, does not
      // skip this attempt. A failure recorded from now on does. TestNG takes the mark for each
      // attempt, so a failure during one retry skips the next one.
      failure.ignoredFailureMark = invoker.currentFailureMark();
      result.add(invokeMethod(tma, testContext.getSuite().getXmlSuite(), failure));
    } while (!failure.instances.isEmpty());
    if (uninvoked != null
        && !arguments.getTestMethod().hasMoreInvocation()
        // The pool runs the lastTimeOnly after-method methods once, after all its invocations.
        && !TestNgMethodUtils.isPooledInvocationClone(arguments.getTestMethod())) {
      // The attempt before this retry did not run the lastTimeOnly after-method methods. It left
      // them for the retry, and the retry did not call the method. Without this code, those
      // methods would not run at all.
      ITestNGMethod[] lastTimeOnly =
          TestNgMethodUtils.filterLastTimeOnlyTeardownMethods(
              arguments.getTestMethod(), arguments.getAfterMethods());
      if (lastTimeOnly.length > 0) {
        runConfigMethods(
            arguments,
            testContext.getSuite().getXmlSuite(),
            uninvoked,
            lastTimeOnly,
            failure.ignoredFailureMark,
            arguments.getTestMethod().getCurrentInvocationCount());
      }
    }
    // The caller keeps this context for the invocations that follow. Those are not retries.
    failure.ignoredFailureMark = IConfigInvoker.NO_IGNORED_FAILURES;
    return failure;
  }

  /**
   * Creates a failed result for a row that does not fit the method. The result holds the row, so
   * the failure belongs to that row.
   */
  private ITestResult resultForRowThatDoesNotFit(
      ITestNGMethod testMethod, Object[] row, TestNGException cause) {
    ITestResult tr = TestResult.newTestResultWithCauseAs(testMethod, m_testContext, cause);
    tr.setParameters(row);
    tr.setStatus(ITestResult.FAILURE);
    return tr;
  }

  /**
   * Sets the status of the error result of a parameter bag. A {@link SkipException} gives a skip. A
   * {@link TestNGException} gives a failure. Any other exception gives a skip, unless the
   * configuration or the data provider asks to fail the test.
   */
  private ITestResult classifyParameterFailure(ParameterBag bag) {
    ITestResult tr = Objects.requireNonNull(bag.errorResult, "a bag with errors carries them");
    Throwable throwable = tr.getThrowable();
    boolean bubbleUpFailures =
        m_configuration.isPropagateDataProviderFailureAsTestFailure() || bag.isBubbleUpFailures();
    boolean failure =
        !(throwable instanceof SkipException)
            && (throwable instanceof TestNGException || bubbleUpFailures);
    tr.setStatus(failure ? ITestResult.FAILURE : ITestResult.SKIP);
    return tr;
  }

  @Override
  public ITestResult failRowThatDoesNotFit(
      ITestNGMethod testMethod, Object[] row, TestNGException cause) {
    ITestResult tr = resultForRowThatDoesNotFit(testMethod, row, cause);
    reportUninvoked(testMethod, tr);
    return tr;
  }

  /**
   * Reports a result for an invocation that did not run. A failed result goes to the failed tests,
   * and any other result to the skipped tests. Then the test listeners get it.
   */
  private void reportUninvoked(ITestNGMethod testMethod, ITestResult tr) {
    if (tr.getStatus() == ITestResult.FAILURE) {
      m_notifier.addFailedTest(testMethod, tr);
    } else {
      m_notifier.addSkippedTest(testMethod, tr);
    }
    runTestResultListener(testMethod, tr);
  }

  @Override
  public void runTestResultListener(ITestResult tr) {
    runTestResultListener(tr.getMethod(), tr);
  }

  /**
   * Runs the test listeners for {@code tr}. {@code testMethod} is the method that ran: in
   * memory-friendly mode, {@code tr} holds a copy of it.
   */
  private void runTestResultListener(ITestNGMethod testMethod, ITestResult tr) {
    // onTestStart calls the listeners in their order. The calls for a finished test, such as
    // onTestSuccess, onTestFailure and onTestSkipped, use the reverse order.
    boolean isFinished = tr.getStatus() != ITestResult.STARTED;
    List<ITestListener> listeners =
        isFinished
            ? ListenerOrderDeterminer.reversedOrder(
                m_notifier.getTestListeners(), m_configuration.getListenerComparator())
            : ListenerOrderDeterminer.order(
                m_notifier.getTestListeners(), m_configuration.getListenerComparator());
    List<ITestListener> exitCode = Collections.singletonList(m_notifier.getExitCodeListener());
    if (m_testContext instanceof TestRunner) {
      ((TestRunner) m_testContext)
          .notifyTestListenersIfNotFrozen(testMethod, tr, listeners, exitCode);
      return;
    }
    TestListenerHelper.runTestListeners(tr, listeners);
    TestListenerHelper.runTestListeners(tr, exitCode);
  }

  private Collection<IDataProviderListener> dataProviderListeners() {
    ISuite suite = this.m_testContext.getSuite();
    Collection<IDataProviderListener> dpListeners = new HashSet<>(this.holder.getListeners());
    if (suite instanceof SuiteRunner) {
      Collection<IDataProviderListener> listeners =
          ((SuiteRunner) suite).getDataProviderListeners();
      dpListeners.addAll(listeners);
    }
    return dpListeners;
  }

  @Override
  public Collection<IParameterResolver> getParameterResolvers() {
    return this.parameterResolverHolder.getResolvers();
  }

  private DataProviderHolder buildDataProviderHolder() {
    DataProviderHolder holder = new DataProviderHolder(m_configuration);
    holder.addListeners(dataProviderListeners());
    holder.addInterceptors(this.holder.getInterceptors());
    return holder;
  }

  /**
   * Checks whether the dependencies of a test method let it run.
   *
   * @param testMethod the test method.
   * @return the reason not to run the method, or {@code null} when it can run.
   */
  private @Nullable String checkDependencies(ITestNGMethod testMethod) {
    // A method with alwaysRun runs, whatever its dependencies did.
    if (testMethod.isAlwaysRun()) {
      return null;
    }

    // Check for a group that does not exist.
    if (testMethod.getMissingGroup() != null && !testMethod.ignoreMissingDependencies()) {
      return "Method "
          + testMethod
          + " depends on nonexistent group \""
          + testMethod.getMissingGroup()
          + "\"";
    }

    // When the method depends on groups, check that the methods of each group passed.
    String[] groups = testMethod.getGroupsDependedUpon();
    ITestNGMethod[] allTestMethods = m_testContext.getAllTestMethods();
    if (null != groups && groups.length > 0) {
      // Find the methods of each group.
      for (String element : groups) {
        ITestNGMethod[] methods =
            MethodGroupsHelper.findMethodsThatBelongToGroup(testMethod, allTestMethods, element);
        if (methods.length == 0 && !testMethod.ignoreMissingDependencies()) {
          // The group has no method.
          return "Method " + testMethod + " depends on nonexistent group \"" + element + "\"";
        }
        if (failuresPresentInUpstreamDependency(testMethod, methods)) {
          return "Method "
              + testMethod
              + " depends on not successfully finished methods in group \""
              + element
              + "\"";
        }
      }
    } // End of the group dependencies.

    // When the method depends on other methods, check that they passed.
    if (TestNgMethodUtils.cannotRunMethodIndependently(testMethod)) {
      ITestNGMethod[] methods = MethodHelper.findDependedUponMethods(testMethod, allTestMethods);

      if (failuresPresentInUpstreamDependency(testMethod, methods)) {
        String methodsInfo =
            Arrays.stream(methods)
                .map(tm -> tm.getQualifiedName() + "() on instance " + lazySafeInstanceLabel(tm))
                .collect(Collectors.joining("\n"));
        return "Method %s() on instance %s depends on not successfully finished methods \n[%s]"
            .formatted(
                testMethod.getQualifiedName(), lazySafeInstanceLabel(testMethod), methodsInfo);
      }
    }

    return null;
  }

  /**
   * Returns a label for the instance of a method. It does not create a lazy {@code @Factory}
   * instance. For an instance that exists, the label is {@code String.valueOf} of the instance.
   */
  private static String lazySafeInstanceLabel(ITestNGMethod method) {
    if (method instanceof BaseTestMethod && !((BaseTestMethod) method).isInstanceInstantiated()) {
      return method.getRealClass().getName() + "@<uninstantiated lazy factory instance>";
    }
    return String.valueOf(method.getInstance());
  }

  /** The time that each wave of a pool gets on top of the time-out, to end on the interrupt. */
  private static final long POOL_WAVE_GRACE_MILLIS = 250;

  private static final Logger LOGGER = Logger.getLogger(TestInvoker.class);

  /** Returns {@code waves} times {@code timeOut} plus the grace, or Long.MAX_VALUE on overflow. */
  private static long poolTimeOut(int waves, long timeOut) {
    if (timeOut > Long.MAX_VALUE - POOL_WAVE_GRACE_MILLIS) {
      return Long.MAX_VALUE;
    }
    long wave = timeOut + POOL_WAVE_GRACE_MILLIS;
    int n = Math.max(1, waves);
    return wave > Long.MAX_VALUE / n ? Long.MAX_VALUE : n * wave;
  }

  /**
   * Reports a pooled invocation that the end of the wait for its pool stopped: a failure with a
   * {@code ThreadTimeoutException} when it started, a skip when it did not. When an interrupt ended
   * the wait, the invocation is skipped with the interrupt as its cause. TestNG drops a later
   * result of the invocation.
   *
   * @return the result, or {@code null} when the invocation got a result of its own in between.
   */
  private @Nullable ITestResult reportUnfinishedPooledInvocation(
      ITestNGMethod invocation,
      boolean taskStarted,
      long poolTimeOut,
      @Nullable InterruptedException interruption) {
    // The task can start and still be in a configuration method, such as a @BeforeMethod. The
    // invocation started only when its test method did.
    boolean started =
        taskStarted
            && (!(m_testContext instanceof TestRunner)
                || ((TestRunner) m_testContext).isInvocationRunning(invocation));
    long timeOut = MethodHelper.calculateTimeOut(invocation);
    // An interrupt of the wait is not a time-out: the invocation is skipped, with the interrupt as
    // its cause.
    Throwable cause =
        interruption != null
            ? interruption
            : started
                ? new ThreadTimeoutException(invocation, timeOut)
                : new ThreadTimeoutException(
                    "Method "
                        + invocation.getQualifiedName()
                        + "() did not start before the time-out "
                        + poolTimeOut
                        + " of its thread pool ran out");
    TestResult tr =
        TestResult.newEndTimeAwareTestResult(
            invocation, m_testContext, cause, System.currentTimeMillis());
    tr.setStatus(started && interruption == null ? ITestResult.FAILURE : ITestResult.SKIP);
    // Count the failure against the successPercentage, as for a failure of the invocation. Only a
    // replacement that TestNG admits counts.
    Runnable countFailure =
        () -> {
          if (tr.getStatus() == ITestResult.FAILURE) {
            countStoppedInvocation(cause, invocation, tr);
          }
        };
    // A started invocation keeps the date of its call, as a result of its own would.
    if (started && invocation instanceof IInvocationStatus) {
      tr.setInvokedAt(((IInvocationStatus) invocation).getInvocationTime());
    }
    if (!(m_testContext instanceof TestRunner)) {
      countFailure.run();
      invocation.incrementCurrentInvocationCount();
      reportUninvoked(invocation, tr);
      return tr;
    }
    List<ITestListener> listeners =
        ListenerOrderDeterminer.reversedOrder(
            m_notifier.getTestListeners(), m_configuration.getListenerComparator());
    List<ITestListener> exitCode = Collections.singletonList(m_notifier.getExitCodeListener());
    return ((TestRunner) m_testContext)
            .takeOverInvocation(invocation, tr, countFailure, listeners, exitCode)
        ? tr
        : null;
  }

  /**
   * Runs the workers of a method with a threadPoolSize on a thread pool, and collects their
   * results. It runs the before-groups methods before the pool, and the after-groups methods when
   * the wait for the pool ends, on the current thread. This cuts thread contention, and keeps the
   * group methods on one thread. The wait also ends when the time-out of the pool runs out: one
   * deadline for the whole pool, with one time-out of the method for each wave of {@code
   * threadPoolSize} invocations. An invocation that the end of the wait stops gets a failure when
   * it started, and a skip when it did not. It can still run then, but TestNG drops its late result
   * (GITHUB-3809).
   */
  private List<ITestResult> runWorkers(
      ITestNGMethod testMethod,
      List<IWorker<ITestNGMethod>> workers,
      int threadPoolSize,
      ConfigurationGroupMethods groupMethods,
      Map<String, String> parameters) {
    // Run the before-groups methods for the original method, on this thread.
    ITestClass testClass = testMethod.getTestClass();
    // Pass the instances to the group methods only when there are before-groups or after-groups
    // methods. So this code does not create a lazy @Factory instance that nothing needs.
    boolean hasGroupConfigs =
        !groupMethods.getBeforeGroupsMethods().isEmpty()
            || !groupMethods.getAfterGroupsMethods().isEmpty();
    IObject.IdentifiableObject[] instances = IObject.objects(testClass, hasGroupConfigs);
    if (hasGroupConfigs) {
      for (IObject.IdentifiableObject instance : instances) {
        GroupConfigMethodArguments arguments =
            new GroupConfigMethodArguments.Builder()
                .forTestMethod(testMethod)
                .withGroupConfigMethods(groupMethods)
                .withParameters(parameters)
                .forInstance(instance.getInstance())
                .build();
        invoker.invokeBeforeGroupsConfigurations(arguments);
      }
    }

    long maxTimeOut =
        workers.parallelStream().map(IWorker::getTimeOut).max(Long::compare).orElse(-1L);
    // The invocations run in waves of threadPoolSize. The pool gets one time-out of the method for
    // each wave. One time-out for the whole pool ran out during the second wave, and its
    // invocations got no result (GITHUB-3809). This is one deadline for the whole pool, estimated
    // from the number of waves. An invocation can still get less than its own time-out, when a
    // configuration method or a retry in the pool uses part of the deadline. The grace of each
    // wave lets an interrupted invocation end. It does not cover configuration methods: when they
    // use the deadline, an invocation that did not start by then is skipped.
    int waves = (workers.size() + threadPoolSize - 1) / Math.max(1, threadPoolSize);
    long poolTimeOut = maxTimeOut <= 0 ? 0 : poolTimeOut(waves, maxTimeOut);
    List<AtomicBoolean> started = new ArrayList<>();
    List<Runnable> tasks = new ArrayList<>();
    for (IWorker<ITestNGMethod> worker : workers) {
      AtomicBoolean began = new AtomicBoolean();
      started.add(began);
      tasks.add(
          () -> {
            began.set(true);
            worker.run();
          });
    }

    ExecutionOutcome outcome =
        ThreadUtil.executeAndWaitForOutcome(
            m_configuration, "methods", tasks, threadPoolSize, poolTimeOut);

    // Collect the results. An invocation that the end of the wait stopped has none: it gets a
    // failure when it started, and a skip when it did not.
    List<ITestResult> result = new ArrayList<>();
    InterruptedException interruption = outcome.getInterruption();
    for (int i = 0; i < workers.size(); i++) {
      IWorker<ITestNGMethod> worker = workers.get(i);
      List<ITestResult> own =
          worker instanceof TestMethodWorker
              ? ((TestMethodWorker) worker).getTestResults()
              : Collections.emptyList();
      result.addAll(own);
      ExecutionOutcome.Task task = outcome.getTask(i);
      Throwable cause = task.getCause();
      if (task.getState() == ExecutionOutcome.State.FAILED && cause != null) {
        // A listener that throws on a pool thread ends its task. The run goes on.
        LOGGER.error("An invocation of " + testMethod.getQualifiedName() + "() failed", cause);
      }
      if (own.isEmpty() && task.getState() == ExecutionOutcome.State.CANCELLED) {
        for (ITestNGMethod invocation : worker.getTasks()) {
          // A listener that throws gets the same handling as on a pool thread: TestNG logs the
          // exception, and reports the other invocations and runs the after-groups methods.
          try {
            ITestResult unfinished =
                reportUnfinishedPooledInvocation(
                    invocation, started.get(i).get(), poolTimeOut, interruption);
            if (unfinished != null) {
              result.add(unfinished);
            }
          } catch (RuntimeException | Error e) {
            LOGGER.error(
                "A listener failed on the result of " + invocation.getQualifiedName() + "()", e);
          }
        }
      }
    }

    try {
      if (hasGroupConfigs) {
        for (IObject.IdentifiableObject instance : instances) {
          GroupConfigMethodArguments arguments =
              new GroupConfigMethodArguments.Builder()
                  .forTestMethod(testMethod)
                  .withGroupConfigMethods(groupMethods)
                  .withParameters(parameters)
                  .forInstance(instance.getInstance())
                  .build();
          invoker.invokeAfterGroupsConfigurations(arguments);
        }
      }
    } finally {
      if (interruption != null) {
        // A listener or an after-groups method can clear the interrupt status, or throw. Keep the
        // status for the caller.
        Thread.currentThread().interrupt();
      }
    }
    return result;
  }

  private boolean failuresPresentInUpstreamDependency(
      ITestNGMethod testMethod, ITestNGMethod[] methods) {
    // Check that each upstream method passed.
    for (ITestNGMethod method : methods) {
      boolean onAnotherInstance = isOnlyOnAnotherInstance(testMethod, method, methods);
      Set<ITestResult> passedTests = m_notifier.getPassedTests(method);
      Set<ITestResult> results =
          onAnotherInstance ? passedTests : keepSameInstances(testMethod, passedTests);
      Set<ITestResult> failedTests = m_notifier.getFailedTests(method);
      Set<ITestResult> skippedAttempts = m_notifier.getSkippedTests(method);
      Set<ITestResult> failedResults =
          onAnotherInstance ? failedTests : keepSameInstances(testMethod, failedTests);
      Set<ITestResult> skippedResults =
          onAnotherInstance ? skippedAttempts : keepSameInstances(testMethod, skippedAttempts);
      // TestNG records a retried attempt as skipped and marks it with ITestResult.wasRetried(). So
      // only a skipped result that was not retried means that the method did not pass. A skipped
      // data provider row does not count as a retry because another row passed. See GITHUB-3805. A
      // failure is never a retried attempt. With data provider rows, a row that failed or was
      // skipped for good must not hide behind a row that passed.
      boolean skippedForGood = skippedResults.stream().anyMatch(result -> !result.wasRetried());

      if (!failedResults.isEmpty() || skippedForGood) {
        // A failed result means that the method did not pass. So does a skipped result that is not
        // a retried attempt.
        return true;
      }

      Optional<ITestResult> found =
          results.parallelStream().filter(testResult -> !testResult.isSuccess()).findAny();
      if (found.isPresent()) {
        return true;
      }
    }
    return false;
  }

  /**
   * Tells whether an upstream method is a {@code dependsOnMethods} dependency that only another
   * instance has. That is so when the instance of the test method has no copy of the method, for
   * example when the dependency is a method of another class. Then the results of the method count,
   * whatever instance they come from. When the instance has a copy of the method, that copy is the
   * dependency, and TestNG leaves out the copies on other instances. TestNG compares the method,
   * not its name. A test method can depend on a method of another class and on a method of its own
   * class with the same name. See GITHUB-2840.
   *
   * @return {@code true} when no copy of the upstream method is bound to the instance of the test
   *     method. It is {@code false} when the test method depends on groups or has no instance.
   */
  // This compares by identity on purpose. See keepSameInstances.
  @SuppressWarnings("ReferenceEquality")
  private static boolean isOnlyOnAnotherInstance(
      ITestNGMethod testMethod, ITestNGMethod upstream, ITestNGMethod[] methods) {
    if (testMethod.getGroupsDependedUpon().length != 0) {
      return false;
    }
    Object instance = testMethod.getInstance();
    if (instance == null || isBoundTo(upstream, instance)) {
      return false;
    }
    ConstructorOrMethod method = upstream.getConstructorOrMethod();
    return Arrays.stream(methods)
        .noneMatch(m -> isBoundTo(m, instance) && method.equals(m.getConstructorOrMethod()));
  }

  /**
   * @return {@code true} when the method is bound to the instance. A lazy {@code @Factory} instance
   *     that does not exist yet cannot be that instance. A call to get it would create it before
   *     its tests run.
   */
  @SuppressWarnings("ReferenceEquality")
  private static boolean isBoundTo(ITestNGMethod method, Object instance) {
    if (method instanceof BaseTestMethod && !((BaseTestMethod) method).isInstanceInstantiated()) {
      return false;
    }
    return method.getInstance() == instance;
  }

  /**
   * @return the results on the instance of the method. When the method depends on groups, it also
   *     keeps the results of other classes.
   */
  // This compares by identity on purpose. The instances are the test objects that a @Factory
  // created, and TestNG does not control their equals. Two instances that the user made equal are
  // still two instances to TestNG. With equals, the results of one would count for the other.
  @SuppressWarnings("ReferenceEquality")
  private Set<ITestResult> keepSameInstances(ITestNGMethod method, Set<ITestResult> results) {
    Class<?> methodRealClass = Utils.requireTestClassOf(method).getRealClass();
    return results
        .parallelStream()
        .filter(
            r -> {
              Object resultInstance = r.getInstance();
              Object instance =
                  resultInstance != null ? resultInstance : r.getMethod().getInstance();
              if (method.getGroupsDependedUpon().length == 0) {
                // With no group dependency, only the instance counts.
                return instance == method.getInstance();
              }
              // Keep the result when it is on another class, or on the same instance.
              boolean unEqualTestClasses = !r.getTestClass().getRealClass().equals(methodRealClass);
              boolean sameInstance = instance == method.getInstance();
              return sameInstance || unEqualTestClasses;
            })
        .collect(Collectors.toSet());
  }

  /**
   * Runs a method that has a threadPoolSize above 1 and an invocationCount above 1. Each invocation
   * runs as a clone of the method, on a thread pool.
   */
  private List<ITestResult> invokePooledTestMethods(
      ITestNGMethod testMethod,
      Map<String, String> parameters,
      ConfigurationGroupMethods groupMethods,
      ITestContext testContext) {
    // Create the workers.
    List<IWorker<ITestNGMethod>> workers = new ArrayList<>();

    List<ITestNGMethod> clones = new ArrayList<>();

    // Create one worker for each invocation.
    for (int i = 0; i < testMethod.getInvocationCount(); i++) {
      // Each invocation runs as a clone of the method, for the report.
      ITestNGMethod clonedMethod = testMethod.clone();
      clones.add(clonedMethod);
      clonedMethod.setInvocationCount(1);
      clonedMethod.setThreadPoolSize(1);
      // The invocations run in parallel, so no invocation is sure to be the first or the last.
      // So the firstTimeOnly and lastTimeOnly methods cannot run in an invocation. They run once,
      // before and after the pool, and the clones must not run them.
      if (clonedMethod instanceof BaseTestMethod) {
        ((BaseTestMethod) clonedMethod).setSkipFirstAndLastTimeOnlyConfigs(true);
      }

      MethodInstance mi = new MethodInstance(clonedMethod);
      workers.add(
          new SingleTestMethodWorker(this, invoker, mi, parameters, testContext, m_classListeners));
    }

    // Run the firstTimeOnly before-method methods once, before the pool starts. So no invocation
    // starts before they finish. See GITHUB-426.
    invokeTimeOnlyConfigurations(testMethod, parameters, true);
    // The invocations share one failure count, which TestNG checks against the successPercentage.
    PooledFailures failures = new PooledFailures(testMethod);
    clones.forEach(clone -> m_pooledFailures.put(clone, failures));
    List<ITestResult> results;
    try {
      results =
          runWorkers(testMethod, workers, testMethod.getThreadPoolSize(), groupMethods, parameters);
    } finally {
      clones.forEach(m_pooledFailures::remove);
      // Run the lastTimeOnly after-method methods once, when the wait for the pool ends.
      invokeTimeOnlyConfigurations(testMethod, parameters, false);
    }
    if (results.isEmpty()
        && clones.stream().anyMatch(TestNgMethodUtils::sawEmptyDataProvider)
        && m_configuration.getEmptyDataProviderBehavior() == EmptyDataProviderBehavior.SKIP) {
      // No invocation has a result, and an invocation found the data provider empty. So report
      // the empty data provider once, for the method.
      return Collections.singletonList(
          reportEmptyDataProvider(testMethod, testContext, System.currentTimeMillis()));
    }
    return results;
  }

  /**
   * Runs the firstTimeOnly before-method methods when {@code before} is {@code true}, or the
   * lastTimeOnly after-method methods when it is {@code false}. It runs them once for a parallel
   * {@code invocationCount}, outside the thread pool. The filter in each invocation cannot do that.
   * When the time-out of the pool runs out, an invocation can still run at the same time as them
   * (GITHUB-3809).
   */
  private void invokeTimeOnlyConfigurations(
      ITestNGMethod testMethod, Map<String, String> parameters, boolean before) {
    ITestClass testClass = Utils.requireTestClassOf(testMethod);
    XmlSuite suite = m_testContext.getSuite().getXmlSuite();
    // The pool belongs to one test method, on one instance. A loop over each factory instance
    // would also run the firstTimeOnly and lastTimeOnly methods of the other instances. A wrapper
    // around a method that is not a BaseTestMethod has no index id. So compare the embedded
    // instance in its place.
    // Check the index id before reading the embedded instance. TestNG must not create a lazy
    // factory instance only to find that it belongs to another pool.
    UUID wanted = TestNgMethodUtils.configInstanceId(testMethod);
    Object owner = wanted == null ? embeddedInstance(testMethod.getInstance()) : null;
    for (IObject.IdentifiableObject identifiable : IObject.objects(testClass, true)) {
      UUID instanceId = identifiable.getInstanceId();
      if (wanted != null && !wanted.equals(instanceId)) {
        continue;
      }
      // The configuration methods use the embedded instance. The object list can still hold the
      // IParameterInfo that a @Factory returned, and isSameInstance compares with equals.
      Object instance = IParameterInfo.embeddedInstance(identifiable.getInstance());
      if (wanted == null && !sameEmbeddedInstance(owner, instance)) {
        continue;
      }
      ITestNGMethod[] configMethods =
          before
              ? TestNgMethodUtils.filterFirstTimeOnlySetupMethods(
                  testMethod,
                  TestNgMethodUtils.filterBeforeTestMethods(
                      instance, testClass, CAN_RUN_FROM_CLASS, instanceId))
              : TestNgMethodUtils.filterLastTimeOnlyTeardownMethods(
                  testMethod,
                  TestNgMethodUtils.filterAfterTestMethods(
                      instance, testClass, CAN_RUN_FROM_CLASS, instanceId));
      if (configMethods.length == 0) {
        continue;
      }
      ConfigMethodArguments cfgArgs =
          new ConfigMethodArguments.Builder()
              .forTestClass(testClass)
              .forTestMethod(testMethod)
              .usingConfigMethodsAs(configMethods)
              .forSuite(suite)
              .usingParameters(parameters)
              .usingInstance(instance)
              .build();
      invoker.invokeConfigurations(cfgArgs);
    }
  }

  /**
   * Tells whether {@code candidate} is the embedded instance of the pooled method. TestNG uses it
   * only when the method has no index id. It keeps a {@code null} candidate, as the filter of
   * before-method and after-method methods does.
   */
  private static boolean sameEmbeddedInstance(@Nullable Object owner, @Nullable Object candidate) {
    if (candidate == null) {
      return true;
    }
    return owner != null && candidate.equals(owner);
  }

  private static @Nullable Object embeddedInstance(@Nullable Object original) {
    if (original == null) {
      return null;
    }
    return IParameterInfo.embeddedInstance(original);
  }

  /**
   * Records the one skipped result of a test method whose data provider gave no row. Then the test
   * listeners get it.
   */
  private ITestResult reportEmptyDataProvider(
      ITestNGMethod testMethod, ITestContext context, long start) {
    TestResult result = TestResult.newEndTimeAwareTestResult(testMethod, context, null, start);
    result.setStatus(ITestResult.SKIP);
    result.setParameters(new Object[0]);
    result.setHost(context.getHost());
    m_notifier.addSkippedTest(testMethod, result);
    runTestResultListener(testMethod, result);
    return result;
  }

  private boolean resultsFrozen() {
    return m_testContext instanceof TestRunner && ((TestRunner) m_testContext).resultsFrozen();
  }

  private void markInvocationStarted(ITestNGMethod method) {
    if (m_testContext instanceof TestRunner) {
      ((TestRunner) m_testContext).markInvocationStarted(method);
    }
  }

  private void markInvocationFinished(ITestNGMethod method) {
    if (m_testContext instanceof TestRunner) {
      ((TestRunner) m_testContext).markInvocationFinished(method);
    }
  }

  private void collectResults(ITestNGMethod testMethod, ITestResult result) {
    if (m_testContext instanceof TestRunner) {
      // The listener call already removed the invocation from the running count. Put the result
      // in the map of its status, when it is not in one yet.
      ((TestRunner) m_testContext).classifyIfNeeded(result);
      return;
    }
    markInvocationFinished(testMethod);
    if (resultsFrozen()) {
      return;
    }
    // Put the result in the map of its status.
    int status = result.getStatus();
    if (ITestResult.SUCCESS == status) {
      m_notifier.addPassedTest(testMethod, result);
    } else if (ITestResult.SKIP == status) {
      m_notifier.addSkippedTest(testMethod, result);
    } else if (ITestResult.FAILURE == status) {
      m_notifier.addFailedTest(testMethod, result);
    } else if (ITestResult.SUCCESS_PERCENTAGE_FAILURE == status) {
      m_notifier.addFailedButWithinSuccessPercentageTest(testMethod, result);
    } else {
      assert false : "UNKNOWN STATUS:" + status;
    }
  }

  @Override
  public void invokeListenersForSkippedTestResult(ITestResult r, IInvokedMethod invokedMethod) {
    if (m_configuration.alwaysRunListeners()) {
      runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, r);
      runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, r);
    }
    runTestResultListener(r);
  }

  private static void setTestStatus(ITestResult result, int status) {
    // Set the status only while it is STARTED. Code can change the status through
    // Reporter.getCurrentTestResult(), and that status stays.
    if (result.getStatus() == ITestResult.STARTED) {
      result.setStatus(status);
    }
  }

  private static class StatusHolder {

    boolean handled = false;
    int originalStatus;
    int status;
  }

  private void handleInvocationResult(
      ITestNGMethod testMethod,
      ITestResult testResult,
      FailureContext failure,
      StatusHolder holder,
      boolean willRetry) {

    if (willRetry) {
      Object instance = testResult.getInstance();
      if (!failure.instances.contains(instance)) {
        failure.instances.add(instance);
      }
      testResult.setStatus(ITestResult.SKIP);
      testResult.setWasRetried(true);
    } else {
      testResult.setStatus(holder.status);
      if (holder.status == ITestResult.FAILURE && !holder.handled) {
        handleFailure(
            Objects.requireNonNull(
                testResult.getThrowable(), "a failed result records what it failed with"),
            testMethod,
            testResult,
            failure);
      }
    }
  }

  /**
   * Counts a failure of {@code testMethod} and checks it against the successPercentage. A
   * data-driven method counts the failures of each row, by its index in the data provider. An
   * invocation of a method with a threadPoolSize counts with the other invocations of the method,
   * against its invocationCount.
   */
  private void handleFailure(
      Throwable throwable,
      ITestNGMethod testMethod,
      ITestResult testResult,
      FailureContext failure) {
    int count = failure.count.incrementAndGet();
    Map<Object, AtomicInteger> counter = failure.counter;
    int invocationCount = testMethod.getInvocationCount();
    PooledFailures pooled = m_pooledFailures.get(testMethod);
    if (pooled == null) {
      if (testMethod.isDataDriven()) {
        count =
            counter.computeIfAbsent(rowOf(testResult), k -> new AtomicInteger()).incrementAndGet();
      }
      handleException(throwable, testMethod, testResult, count, invocationCount);
      return;
    }
    if (m_testContext instanceof TestRunner) {
      // The time-out of the pool can report this invocation at the same time. TestRunner decides
      // under its lock which of the two counts the failure, so the failure counts once. When the
      // invocation was taken over, TestNG drops this late result, and it does not count. See
      // GITHUB-3809.
      ((TestRunner) m_testContext)
          .countPooledFailure(
              testMethod,
              () -> countPooledFailure(throwable, testMethod, testResult, pooled, true));
      return;
    }
    countPooledFailure(throwable, testMethod, testResult, pooled, true);
  }

  /**
   * Counts the failure of an invocation of a method with a threadPoolSize, with the other
   * invocations of the method, and checks it against the successPercentage.
   *
   * @param increment {@code false} when the invocation already counted its failure: the result only
   *     gets the status of the current count.
   */
  private void countPooledFailure(
      Throwable throwable,
      ITestNGMethod testMethod,
      ITestResult testResult,
      PooledFailures pooled,
      boolean increment) {
    AtomicInteger total =
        testMethod.isDataDriven()
            ? pooled.counter.computeIfAbsent(rowOf(testResult), k -> new AtomicInteger())
            : pooled.count;
    int count = increment ? total.incrementAndGet() : Math.max(1, total.get());
    handleException(throwable, testMethod, testResult, count, pooled.invocationCount);
  }

  /**
   * Counts the failure of the replacement of a stopped pooled invocation. When the invocation
   * already counted the failure of its current call, the replacement only gets the status of the
   * current count. It runs under the lock of TestRunner. See GITHUB-3809.
   */
  private void countStoppedInvocation(
      Throwable throwable, ITestNGMethod invocation, ITestResult replacement) {
    PooledFailures pooled = m_pooledFailures.get(invocation);
    if (pooled == null) {
      handleFailure(throwable, invocation, replacement, new FailureContext());
      return;
    }
    boolean counted =
        m_testContext instanceof TestRunner
            && ((TestRunner) m_testContext).hasCountedPooledFailure(invocation);
    countPooledFailure(throwable, invocation, replacement, pooled, !counted);
  }

  /**
   * Returns the key of the row of a result: its index in the data provider. Two rows can have the
   * same text, so a key from the text would count them as one row. A result with no index uses the
   * text of its parameters.
   */
  private static Object rowOf(ITestResult testResult) {
    int index = testResult.getParameterIndex();
    return index >= 0 ? (Object) index : Arrays.toString(testResult.getParameters());
  }

  /**
   * Tells whether {@code testMethod} gets its parameters from a data provider. {@link
   * ITestNGMethod#isDataDriven()} only reads the {@code @Test} of the method, but a {@code @Test}
   * on the class can name the data provider too, and {@link Parameters} merges the two. So the
   * class annotation is checked as well.
   */
  private boolean isDataDriven(ITestNGMethod testMethod) {
    if (testMethod.isDataDriven()) {
      return true;
    }
    ITestAnnotation classLevel =
        AnnotationHelper.findTest(annotationFinder(), testMethod.getRealClass());
    return classLevel != null
        && (!classLevel.getDataProvider().trim().isEmpty()
            || (classLevel.getDataProviderClass() != null
                && classLevel.getDataProviderClass() != Object.class)
            || !classLevel.getDataProviderDynamicClass().isEmpty());
  }

  /** The failures of the invocations of a method with a threadPoolSize. */
  private static final class PooledFailures {

    /** The invocationCount of the method. Each invocation runs as a clone whose count is 1. */
    final int invocationCount;

    final AtomicInteger count = new AtomicInteger();
    final Map<Object, AtomicInteger> counter = new ConcurrentHashMap<>();

    PooledFailures(ITestNGMethod testMethod) {
      this.invocationCount = testMethod.getInvocationCount();
    }

    /**
     * The number of failures that the successPercentage of {@code testMethod} tolerates, counted
     * against the invocationCount of the method. This is the same allowance that {@link
     * BaseInvoker#handleException} uses to mark a failure as within the success percentage.
     */
    long failuresAllowed(ITestNGMethod testMethod) {
      return (100L - testMethod.getSuccessPercentage()) * invocationCount / 100;
    }
  }

  private boolean shouldRetryTestMethod(
      ITestNGMethod testMethod,
      ITestResult testResult,
      FailureContext failure,
      StatusHolder holder) {
    IRetryAnalyzer retryAnalyzer = testMethod.getRetryAnalyzer(testResult);

    return retryAnalyzer != null
        && holder.status == ITestResult.FAILURE
        && failure.instances != null
        && retryAnalyzer.retry(testResult);
  }

  // The arguments hold the parameter values and the row index. So the parallel rows of a data
  // provider do not share them.
  private ITestResult invokeMethod(
      TestMethodArguments arguments, XmlSuite suite, FailureContext failureContext) {
    // Each caller builds the arguments with the values of this invocation. The template that the
    // invocation loop starts from does not reach this method.
    Object[] parameterValues = Objects.requireNonNull(arguments.getParameterValues());
    // Read the count once. Another invocation can increase the shared counter before this one
    // looks up its own configuration failure. The teardown runs after this invocation increases
    // the counter, so it uses the next value. So a setup failure recorded for this count skips the
    // test, but not the after-method methods. With the default configfailurepolicy, TestNG records
    // the failure for the class instead, and that record skips the after-method methods too.
    int invocationCount = arguments.getTestMethod().getCurrentInvocationCount();
    int teardownCount = invocationCount + 1;
    TestResult testResult =
        TestResult.newTestResult(
            arguments.getTestMethod(), parameterValues, arguments.getParametersIndex());
    testResult.setHost(m_testContext.getHost());

    GroupConfigMethodArguments cfgArgs =
        new GroupConfigMethodArguments.Builder()
            .forTestMethod(arguments.getTestMethod())
            .withGroupConfigMethods(arguments.getGroupMethods())
            .withParameters(arguments.getParameters())
            .forInstance(arguments.getInstance())
            .build();
    invoker.invokeBeforeGroupsConfigurations(cfgArgs);

    ITestNGMethod[] setupConfigMethods =
        TestNgMethodUtils.filterSetupConfigurationMethods(
            arguments.getTestMethod(), arguments.getBeforeMethods());
    runConfigMethods(
        arguments,
        suite,
        testResult,
        setupConfigMethods,
        failureContext.ignoredFailureMark,
        invocationCount);

    long startTime = System.currentTimeMillis();
    InvokedMethod invokedMethod = new InvokedMethod(startTime, testResult);

    if (invoker.hasConfigurationFailureFor(
        null,
        arguments.getTestMethod(),
        arguments.getTestMethod().getGroups(),
        arguments.getTestClass(),
        arguments.getInstance(),
        failureContext.ignoredFailureMark,
        arguments.getParametersIndex(),
        invocationCount)) {
      Throwable exception =
          ExceptionUtils.getExceptionDetails(m_testContext, arguments.getInstance());
      ITestResult result =
          registerSkippedTestResult(
              arguments.getTestMethod(), System.currentTimeMillis(), exception, testResult);
      m_notifier.addSkippedTest(arguments.getTestMethod(), result);
      // A skip ends this call, as a result does. With an invocationTimeOut, no invocation of this
      // call is left to run.
      countInvocations(arguments.getTestMethod());
      invokedMethod = new InvokedMethod(startTime, result);
      invokeListenersForSkippedTestResult(result, invokedMethod);
      runAfterConfigurations(
          arguments, suite, result, failureContext.ignoredFailureMark, teardownCount, false);
      runAfterGroupsConfigurations(arguments);

      return result;
    }

    // Run the test method.
    boolean skippedForDryRun = false;
    try {
      testResult =
          TestResult.newTestResultFrom(testResult, m_testContext, System.currentTimeMillis());
      // Create the invoked method again, because the test result is new.
      invokedMethod = new InvokedMethod(invokedMethod.getDate(), testResult);

      testResult.setStatus(ITestResult.STARTED);

      Reporter.setCurrentTestResult(testResult);

      // Fix from ansgarkonermann. The finally block uses invokedMethod, and it runs when a test
      // listener throws. So invokedMethod must have a value before this point.
      if (!m_suiteState.isFailed()) {
        runTestResultListener(arguments.getTestMethod(), testResult);
      }

      log(3, "Invoking " + arguments.getTestMethod().getQualifiedName());
      runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, testResult);
      if (testResult.getStatus() == ITestResult.SKIP) {
        return testResult;
      }

      if (arguments.getTestMethod() instanceof IInvocationStatus) {
        ((IInvocationStatus) arguments.getTestMethod()).setInvokedAt(invokedMethod.getDate());
      }
      // The result keeps the date of this call. The method keeps the date of its last call only.
      // See GITHUB-3785.
      testResult.setInvokedAt(invokedMethod.getDate());

      Method thisMethod = arguments.getTestMethod().getConstructorOrMethod().requireMethod();

      if (RuntimeBehavior.isDryRun()) {
        skippedForDryRun = true;
        setTestStatus(testResult, ITestResult.SUCCESS);
        return testResult;
      }

      // When the test class is an IHookable, call the method through its run() method. Otherwise
      // use the IHookable of the configuration, when there is one.
      IHookable hookableInstance =
          IHookable.class.isAssignableFrom(arguments.getTestMethod().getRealClass())
              ? (IHookable) arguments.getInstance()
              : m_configuration.getHookable();

      boolean willfullyIgnored = false;
      markInvocationStarted(arguments.getTestMethod());
      if (MethodHelper.calculateTimeOut(arguments.getTestMethod()) <= 0) {
        if (hookableInstance != null) {
          willfullyIgnored =
              !MethodInvocationHelper.invokeHookable(
                  arguments.getInstance(),
                  parameterValues,
                  hookableInstance,
                  thisMethod,
                  testResult);
        } else {
          // No IHookable. Call the method directly.
          MethodInvocationHelper.invokeMethod(thisMethod, arguments.getInstance(), parameterValues);
        }
        if (!willfullyIgnored) {
          setTestStatus(testResult, ITestResult.SUCCESS);
        }
      } else {
        // The method has a time-out.
        willfullyIgnored =
            !MethodInvocationHelper.invokeWithTimeout(
                m_configuration,
                arguments.getTestMethod(),
                arguments.getInstance(),
                parameterValues,
                testResult,
                hookableInstance);
      }
      boolean testStatusRemainedUnchanged = testResult.isNotRunning();
      boolean throwException = !RuntimeBehavior.ignoreCallbackInvocationSkips();
      if (throwException
          && hookableInstance != null
          && willfullyIgnored
          && testStatusRemainedUnchanged) {
        TestNotInvokedException tn = new TestNotInvokedException(arguments.getTestMethod());
        testResult.setThrowable(tn);
        setTestStatus(testResult, ITestResult.FAILURE);
      }
    } catch (InvocationTargetException ite) {
      testResult.setThrowable(ite.getCause());
      setTestStatus(testResult, ITestResult.FAILURE);
    } catch (ThreadExecutionException tee) { // It can wrap a TestNGRuntimeException.
      // TestNG creates this exception only with a cause.
      Throwable cause = Objects.requireNonNull(tee.getCause());
      if (TestNGRuntimeException.class.equals(cause.getClass())) {
        testResult.setThrowable(cause.getCause());
      } else {
        testResult.setThrowable(cause);
      }
      setTestStatus(testResult, ITestResult.FAILURE);
    } catch (Throwable thr) { // Any other exception.
      testResult.setThrowable(thr);
      int status = ITestResult.FAILURE;
      if (thr instanceof SkipException) {
        status = ITestResult.SKIP;
      }
      setTestStatus(testResult, status);
    } finally {
      // Set the end time first.
      testResult.setEndMillis(System.currentTimeMillis());
      // The method returned, so the <test> makes progress, even while the listeners below run.
      if (m_testContext instanceof TestRunner) {
        ((TestRunner) m_testContext).markProgress();
      }
      cleanInterruptStatus();
      ExpectedExceptionsHolder expectedExceptionClasses =
          new ExpectedExceptionsHolder(
              annotationFinder(),
              arguments.getTestMethod(),
              new RegexpExpectedExceptionsHolder(annotationFinder(), arguments.getTestMethod()));
      StatusHolder holder =
          considerExceptions(
              arguments.getTestMethod(),
              testResult,
              expectedExceptionClasses,
              failureContext,
              skippedForDryRun);
      // considerExceptions can change the status. So set the status from the holder.
      testResult.setStatus(holder.status);
      runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, testResult);
      updateStatusHolderAccordingToTestResult(testResult, holder);
      boolean willRetryMethod =
          shouldRetryTestMethod(arguments.getTestMethod(), testResult, failureContext, holder);
      handleInvocationResult(
          arguments.getTestMethod(), testResult, failureContext, holder, willRetryMethod);

      // When the result has a throwable, the method has parameters, and no retry follows, record
      // the index of the row. The check is for parameters, not for a data provider.
      // An invocation number names a row of the parameters of this method, and nothing else. The
      // instance that a @Factory created is a separate value. FailedReporter records it as the
      // factory-instances attribute. If TestNG wrote the instance here, it would overwrite the
      // row index, and testng-failed.xml would run the wrong rows.
      if (testResult.getThrowable() != null && parameterValues.length > 0 && !willRetryMethod) {
        arguments.getTestMethod().addFailedInvocationNumber(arguments.getParametersIndex());
      }

      // Count the invocations that this call stands for.
      countInvocations(arguments.getTestMethod());

      runTestResultListener(arguments.getTestMethod(), testResult);

      collectResults(arguments.getTestMethod(), testResult);

      runAfterConfigurations(
          arguments,
          suite,
          testResult,
          failureContext.ignoredFailureMark,
          teardownCount,
          willRetryMethod);
      if (!willRetryMethod) {
        runAfterGroupsConfigurations(arguments);
      }

      // Clear the current test result last. If TestNG cleared it earlier, it would drop the
      // Reporter.log() calls of the listeners.
      Reporter.setCurrentTestResult(null);
    }

    return testResult;
  }

  /**
   * Counts the invocations that one call of a test method stands for. Without an {@code
   * invocationTimeOut}, one call is one invocation. With an {@code invocationTimeOut}, one call
   * runs all the {@code invocationCount} invocations. So the call counts as all of them, even when
   * a setup failure, a failure or the time-out stops it early. Then the {@code lastTimeOnly}
   * configuration methods run after the call, unless TestNG retries it.
   *
   * <p>The count is the number of invocations whose result TestNG has. It is not the number of
   * invocations that have ended. After the time-out, an invocation that ignores the interrupt can
   * still run. TestNG does not wait for it.
   */
  private static void countInvocations(ITestNGMethod method) {
    int invocations = method.getInvocationTimeOut() > 0 ? method.getInvocationCount() : 1;
    for (int i = 0; i < invocations; i++) {
      method.incrementCurrentInvocationCount();
    }
  }

  private static void cleanInterruptStatus() {
    if (Thread.currentThread().isInterrupted()) {
      Thread.interrupted();
    }
  }

  /**
   * Runs the after-method methods of one invocation.
   *
   * @param retrying whether TestNG retries the invocation. Then the {@code lastTimeOnly}
   *     configuration methods wait for the retry. The retry can need what they release. They would
   *     also run once more after the retry.
   */
  private void runAfterConfigurations(
      TestMethodArguments arguments,
      XmlSuite suite,
      ITestResult testResult,
      long ignoredFailureMark,
      int invocationCount,
      boolean retrying) {
    ITestNGMethod[] teardownConfigMethods =
        TestNgMethodUtils.filterTeardownConfigurationMethods(
            arguments.getTestMethod(), arguments.getAfterMethods(), retrying);
    runConfigMethods(
        arguments, suite, testResult, teardownConfigMethods, ignoredFailureMark, invocationCount);
  }

  private void runAfterGroupsConfigurations(TestMethodArguments arguments) {
    GroupConfigMethodArguments grpArgs =
        new GroupConfigMethodArguments.Builder()
            .forTestMethod(arguments.getTestMethod())
            .withGroupConfigMethods(arguments.getGroupMethods())
            .withParameters(arguments.getParameters())
            .forInstance(arguments.getInstance())
            .build();

    invoker.invokeAfterGroupsConfigurations(grpArgs);
  }

  private void runConfigMethods(
      TestMethodArguments arguments,
      XmlSuite suite,
      ITestResult testResult,
      ITestNGMethod[] configMethods,
      long ignoredFailureMark,
      int invocationCount) {
    ConfigMethodArguments cfgArgs =
        new ConfigMethodArguments.Builder()
            .forTestClass(arguments.getTestClass())
            .forTestMethod(arguments.getTestMethod())
            .usingConfigMethodsAs(configMethods)
            .forSuite(suite)
            .usingParameters(arguments.getParameters())
            .usingParameterValues(arguments.getParameterValues())
            .usingInstance(arguments.getInstance())
            .withResult(testResult)
            .ignoringFailuresUpTo(ignoredFailureMark)
            .withParametersIndex(arguments.getParametersIndex())
            .withInvocationCount(invocationCount)
            .build();
    invoker.invokeConfigurations(cfgArgs);
  }

  @Override
  public ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod,
      long start,
      @Nullable Throwable throwable,
      Object[] parameterValues) {
    return registerSkippedTestResult(testMethod, start, throwable, parameterValues, null);
  }

  @Override
  public ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod, long start, @Nullable Throwable throwable, ITestResult source) {
    return registerSkippedTestResult(testMethod, start, throwable, source.getParameters(), source);
  }

  private ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod,
      long start,
      @Nullable Throwable throwable,
      Object[] parameterValues,
      @Nullable ITestResult source) {
    ITestResult result =
        TestResult.newEndTimeAwareTestResult(testMethod, m_testContext, throwable, start);
    if (source != null) {
      TestResult.copyAttributes(source, result);
    }
    // Set each value of the result before the listeners learn that it started.
    result.setParameters(parameterValues);
    result.setStatus(ITestResult.STARTED);
    try {
      runTestResultListener(testMethod, result);
    } catch (SkipException skippedByListener) {
      // The invocation does not run in any case. A listener can skip a test from onTestStart. Here
      // the test stays skipped, for the reason it already has. If the exception left this method,
      // the caller could report a failure, drop the rows that follow, or stop the run. See
      // GITHUB-2721.
    }
    result.setStatus(TestResult.SKIP);
    Reporter.setCurrentTestResult(result);
    return result;
  }

  private static final AutoCloseableLock internalLock = new AutoCloseableLock();

  private StatusHolder considerExceptions(
      ITestNGMethod tm,
      ITestResult testResult,
      ExpectedExceptionsHolder exceptionsHolder,
      FailureContext failure,
      boolean skippedForDryRun) {
    try (AutoCloseableLock ignore = internalLock.lock()) {
      return considerExceptionsInternal(
          tm, testResult, exceptionsHolder, failure, skippedForDryRun);
    }
  }

  private StatusHolder considerExceptionsInternal(
      ITestNGMethod tm,
      ITestResult testResult,
      ExpectedExceptionsHolder exceptionsHolder,
      FailureContext failure,
      boolean skippedForDryRun) {
    StatusHolder holder = new StatusHolder();
    int status = testResult.getStatus();
    holder.handled = false;

    Throwable ite = testResult.getThrowable();
    if (status == ITestResult.FAILURE && ite != null) {

      // The call threw. Check whether the method expects that exception.
      if (exceptionsHolder != null) {
        if (exceptionsHolder.isExpectedException(ite)) {
          testResult.setStatus(ITestResult.SUCCESS);
          status = ITestResult.SUCCESS;
        } else {
          if (isSkipExceptionAndSkip(ite)) {
            status = ITestResult.SKIP;
          } else {
            testResult.setThrowable(exceptionsHolder.wrongException(ite));
            status = ITestResult.FAILURE;
          }
        }
      } else {
        handleFailure(ite, tm, testResult, failure);
        holder.handled = true;
        status = testResult.getStatus();
      }
    } else if (status != ITestResult.SKIP && exceptionsHolder != null && !skippedForDryRun) {
      TestException exception = exceptionsHolder.noException(tm);
      if (exception != null) {
        testResult.setThrowable(exception);
        status = ITestResult.FAILURE;
      }
    }
    holder.originalStatus = testResult.getStatus();
    holder.status = status;
    return holder;
  }

  private static void updateStatusHolderAccordingToTestResult(
      ITestResult testResult, StatusHolder holder) {
    if (holder.originalStatus != testResult.getStatus()) {
      holder.status = testResult.getStatus();
    }
  }

  private class MethodInvocationAgent {

    private final ITestContext context;
    private final List<ITestResult> result = new ArrayList<>();
    private final FailureContext failure = new FailureContext();
    private final ITestInvoker invoker;
    private final TestMethodArguments arguments;

    public MethodInvocationAgent(
        TestMethodArguments arguments, ITestInvoker invoker, ITestContext context) {
      this.arguments = arguments;
      this.invoker = invoker;
      this.context = context;
    }

    public List<ITestResult> getResult() {
      return result;
    }

    public int invoke(int invCount) {
      AtomicInteger invocationCount = new AtomicInteger(invCount);
      long start = System.currentTimeMillis();

      Map<String, String> allParameterNames = new HashMap<>();
      int verbose = context.getCurrentXmlTest().getVerbose();
      ParameterHandler handler =
          new ParameterHandler(
              m_configuration.getObjectFactory(),
              annotationFinder(),
              buildDataProviderHolder(),
              getParameterResolvers(),
              verbose);

      ParameterBag bag =
          handler.createParameters(
              arguments.getTestMethod(),
              arguments.getParameters(),
              allParameterNames,
              context,
              arguments.getInstance());

      if (bag.hasErrors()) {
        ITestResult tr = classifyParameterFailure(bag);
        reportUninvoked(arguments.getTestMethod(), tr);
        result.add(tr);
        return invocationCount.get();
      }

      ParameterHolder parameterHolder = Objects.requireNonNull(bag.parameterHolder);
      KeptRows allParameterValues = new KeptRows(parameterHolder.parameters);

      try {
        if (parameterHolder.origin == ParameterHolder.ParameterOrigin.ORIGIN_DATA_PROVIDER
            && !allParameterValues.hasNext()) {
          // Only record it. This invocation has no row, but a later one can still get rows. The
          // skipped result is for the method, not for one invocation. So the caller reports it
          // once, and only when the method has no result.
          TestNgMethodUtils.markEmptyDataProviderSeen(arguments.getTestMethod());
          if (m_configuration.getEmptyDataProviderBehavior() == EmptyDataProviderBehavior.SKIP) {
            return invocationCount.get();
          }
        }

        IMethodRunner runner = this.invoker.getRunner();
        if (bag.runInParallel()) {
          List<ITestResult> parallel =
              runner.runInParallel(
                  arguments,
                  this.invoker,
                  context,
                  invocationCount,
                  failure,
                  allParameterValues,
                  m_skipFailedInvocationCounts);
          result.addAll(parallel);
        } else {
          List<ITestResult> sequential =
              runner.runInSequence(
                  arguments,
                  this.invoker,
                  context,
                  invocationCount,
                  failure,
                  allParameterValues,
                  m_skipFailedInvocationCounts);
          result.addAll(sequential);
        }
        if (parameterHolder.origin == ParameterHolder.ParameterOrigin.ORIGIN_DATA_PROVIDER
            && !allParameterValues.keptARow()) {
          // No row reached the runner. The indices leave out each row of the data provider, or it
          // returned none. For this method, both are a data provider with no row. So the caller
          // reports the method as it reports an empty data provider.
          TestNgMethodUtils.markEmptyDataProviderSeen(arguments.getTestMethod());
        }
      } catch (Throwable cause) {
        ITestResult r =
            TestResult.newEndTimeAwareTestResult(
                arguments.getTestMethod(), m_testContext, cause, start);
        Optional.ofNullable(Reporter.getCurrentTestResult())
            .ifPresent(it -> TestResult.copyAttributes(it, r));
        r.setStatus(TestResult.FAILURE);
        result.add(r);
        // Record the failure before the listeners run. TestNG is here because something threw.
        // When a listener threw, it can throw again. Then TestNG would not record the failure, and
        // the exit status would miss it. See GITHUB-3238.
        m_notifier.addFailedTest(arguments.getTestMethod(), r);
        runTestResultListener(arguments.getTestMethod(), r);
      } finally {
        // MethodRunner reads the rows on this thread, and runInParallel waits for each invocation
        // to finish. So no code reads the data provider any more, and it is safe to close it.
        parameterHolder.close();
      }
      return invocationCount.get();
    }
  }

  /**
   * Passes on the rows of a data provider, and records whether one of them is not {@code null}. A
   * {@code null} row is a row that the indices leave out, as {@code FilteredParameters} explains.
   */
  private static final class KeptRows implements Iterator<Object @Nullable []> {

    private final Iterator<Object @Nullable []> rows;
    private boolean keptARow;

    KeptRows(Iterator<Object @Nullable []> rows) {
      this.rows = rows;
    }

    @Override
    public boolean hasNext() {
      return rows.hasNext();
    }

    @Override
    public Object @Nullable [] next() {
      Object @Nullable [] next = rows.next();
      if (next != null) {
        keptARow = true;
      }
      return next;
    }

    /** @return {@code true} when {@link #next()} returned a row that is not {@code null}. */
    boolean keptARow() {
      return keptARow;
    }
  }
}
