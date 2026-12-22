package org.testng.concurrency.rejected;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.thread.graph.TestNGFutureTask;
import org.testng.reporters.XMLReporter;
import org.testng.xml.XmlSuite;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import test.SimpleBaseTest;

/**
 * A worker that the pool rejects, or whose task the pool cancels before it starts, never runs.
 * TestNG reports its method as skipped, with the rejection or the cancellation as the cause, and
 * skips the methods that depend on it. The other methods run, and the run ends.
 */
public class RejectedWorkerTest extends SimpleBaseTest {

  @DataProvider
  public Object[][] pools() {
    List<Object[]> rows = new ArrayList<>();
    for (boolean globalThreadPool : new boolean[] {false, true}) {
      for (boolean threadAffinity : new boolean[] {false, true}) {
        for (boolean cancelInsteadOfReject : new boolean[] {false, true}) {
          rows.add(new Object[] {globalThreadPool, threadAffinity, cancelInsteadOfReject});
        }
      }
    }
    return rows.toArray(new Object[0][]);
  }

  @Test(dataProvider = "pools", timeOut = 30_000)
  public void aRejectedMethodIsSkippedAndItsDependentDoesNotRun(
      boolean globalThreadPool, boolean threadAffinity, boolean cancelInsteadOfReject) {
    String previous = System.getProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY);
    System.setProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY, String.valueOf(threadAffinity));
    try {
      XmlSuite suite = createXmlSuite("suite", "test", RejectedSample.class);
      suite.setParallel(XmlSuite.ParallelMode.METHODS);
      suite.setThreadCount(2);
      suite.shouldUseGlobalThreadPool(globalThreadPool);
      File outputDirectory = createDirInTempDir(UUID.randomUUID().toString());
      TestNG testng = create(outputDirectory.toPath(), suite);
      testng.addListener(new XMLReporter());
      RejectingExecutorServiceFactory factory =
          new RejectingExecutorServiceFactory(cancelInsteadOfReject, "upstream");
      testng.setExecutorServiceFactory(factory);
      TestListenerAdapter listener = new TestListenerAdapter();
      testng.addListener(listener);

      testng.run();

      assertThat(factory.rejections()).isEqualTo(1);
      assertThat(names(listener.getPassedTests())).containsExactly("independent");
      assertThat(listener.getFailedTests()).isEmpty();
      assertThat(names(listener.getSkippedTests()))
          .containsExactlyInAnyOrder("upstream", "dependent");
      ITestResult upstream = find(listener.getSkippedTests(), "upstream");
      assertThat(upstream.getThrowable())
          .isInstanceOf(
              cancelInsteadOfReject
                  ? TestNGFutureTask.CancelledBeforeStartException.class
                  : RejectedExecutionException.class);
      ITestResult dependent = find(listener.getSkippedTests(), "dependent");
      assertThat(dependent.getThrowable())
          .hasMessageContaining("depends on not successfully finished methods");
      // Skipped tests and no failed one.
      assertThat(testng.getStatus()).isEqualTo(ExitCode.SKIPPED);
      assertThat(testng.hasFailure()).isFalse();
      Element reported = reportedMethod(outputDirectory, "upstream");
      assertThat(reported.getAttribute("status")).isEqualTo("SKIP");
      assertThat(reported.getTextContent())
          .contains(
              cancelInsteadOfReject
                  ? TestNGFutureTask.CancelledBeforeStartException.class.getName()
                  : RejectedExecutionException.class.getName() + ": rejected on purpose");
    } finally {
      if (previous == null) {
        System.clearProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY);
      } else {
        System.setProperty(RuntimeBehavior.TESTNG_THREAD_AFFINITY, previous);
      }
    }
  }

  /**
   * With {@code time-out="0"}, TestNG waits for the graph with no time-out (GITHUB-3836). A
   * rejected worker must still let the graph finish, so the run ends.
   */
  @Test(dataProvider = "globalThreadPool", timeOut = 30_000, description = "GITHUB-3836")
  public void aRejectedMethodDoesNotKeepARunWithTimeOutZeroOpen(boolean globalThreadPool) {
    XmlSuite suite = createXmlSuite("suite", "test", RejectedSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    suite.setTimeOut("0");
    suite.shouldUseGlobalThreadPool(globalThreadPool);
    TestNG testng = create(suite);
    testng.setExecutorServiceFactory(new RejectingExecutorServiceFactory(false, "upstream"));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests())).containsExactly("independent");
    assertThat(names(listener.getSkippedTests()))
        .containsExactlyInAnyOrder("upstream", "dependent");
  }

  @DataProvider
  public Object[][] globalThreadPool() {
    return new Object[][] {{false}, {true}};
  }

  /**
   * A suite whose worker the pool rejects never runs, so it has no result. TestNG logs it and fails
   * the run, and the other suites run. The rejected suite can be the child suite of another suite:
   * the parent suite runs after it, as after a child suite that ran.
   */
  @Test(dataProvider = "suiteLayouts", timeOut = 30_000)
  public void aRejectedSuiteFailsTheRunAndTheOtherSuitesRun(
      boolean asChildSuite, boolean cancelInsteadOfReject) {
    XmlSuite kept = createXmlSuite("kept", "kept-test", PassingSample.class);
    XmlSuite rejected = createXmlSuite("rejected", "rejected-test", PassingSample.class);
    TestNG testng;
    if (asChildSuite) {
      kept.getChildSuites().add(rejected);
      rejected.setParentSuite(kept);
      testng = create(kept);
    } else {
      testng = create(kept, rejected);
    }
    testng.setSuiteThreadPoolSize(2);
    RejectingExecutorServiceFactory factory =
        new RejectingExecutorServiceFactory(cancelInsteadOfReject, "rejected");
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(1);
    assertThat(listener.getPassedTests())
        .singleElement()
        .satisfies(r -> assertThat(r.getTestContext().getName()).isEqualTo("kept-test"));
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests()).isEmpty();
    assertThat(testng.getStatus())
        .withFailMessage("a suite that never ran must fail the run, got %d", testng.getStatus())
        .isEqualTo(ExitCode.FAILED);
    assertThat(testng.hasFailure()).isTrue();
  }

  /**
   * When the pool rejects each suite, or cancels its task before it starts, nothing runs. The run
   * fails: it does not end with 8.
   */
  @Test(dataProvider = "cancelInsteadOfReject", timeOut = 30_000)
  public void aRunWhoseSuitesAreAllRejectedFails(boolean cancelInsteadOfReject) {
    XmlSuite first = createXmlSuite("first", "first-test", PassingSample.class);
    XmlSuite second = createXmlSuite("second", "second-test", PassingSample.class);
    TestNG testng = create(first, second);
    testng.setSuiteThreadPoolSize(2);
    RejectingExecutorServiceFactory factory =
        new RejectingExecutorServiceFactory(cancelInsteadOfReject, "first", "second");
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(2);
    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getSkippedTests()).isEmpty();
    assertThat(testng.getStatus()).isEqualTo(ExitCode.FAILED);
    assertThat(testng.hasFailure()).isTrue();
  }

  @DataProvider
  public Object[][] cancelInsteadOfReject() {
    return new Object[][] {{false}, {true}};
  }

  /**
   * One worker can run several methods. When the pool rejects it and a listener throws for the
   * first method, the second method still gets its skipped result, and the method that depends on
   * it does not run. Each listener call for the second method still happens.
   */
  @Test(dataProvider = "throwingCalls", timeOut = 30_000)
  public void aThrowingListenerDoesNotHideTheOtherRejectedMethods(ThrowingListener.Call call) {
    XmlSuite suite =
        createXmlSuite("suite", "test", RejectedPairSample.class, DependsOnSecondSample.class);
    suite.setParallel(XmlSuite.ParallelMode.CLASSES);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    RejectingExecutorServiceFactory factory = new RejectingExecutorServiceFactory(false, "first");
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    ThrowingListener throwing = new ThrowingListener(call);
    testng.addListener(throwing);
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(1);
    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(names(listener.getSkippedTests()))
        .containsExactlyInAnyOrder("first", "second", "dependent");
    assertThat(throwing.skipped())
        .as("each method of the rejected worker reaches onTestSkipped")
        .contains("first", "second");
    assertThat(find(listener.getSkippedTests(), "second").getThrowable())
        .isInstanceOf(RejectedExecutionException.class);
    assertThat(find(listener.getSkippedTests(), "dependent").getThrowable())
        .hasMessageContaining("depends on not successfully finished methods");
    assertThat(testng.getStatus()).isEqualTo(ExitCode.SKIPPED);
  }

  @DataProvider
  public Object[][] throwingCalls() {
    return Arrays.stream(ThrowingListener.Call.values())
        .map(call -> new Object[] {call})
        .toArray(Object[][]::new);
  }

  /**
   * A worker that is rejected, or cancelled before it starts, still retires its methods from class
   * completion and group bookkeeping. The class teardown and the teardown of the shared group then
   * run once, after the last accepted method.
   */
  @Test(dataProvider = "cancelInsteadOfReject", timeOut = 30_000)
  public void aRejectedMethodCompletesClassAndGroupBookkeeping(boolean cancelInsteadOfReject) {
    RejectedLifecycleSample.reset();
    XmlSuite suite = createXmlSuite("suite", "test", RejectedLifecycleSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    RejectingExecutorServiceFactory factory =
        new RejectingExecutorServiceFactory(cancelInsteadOfReject, "rejected");
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(1);
    assertThat(names(listener.getPassedTests())).containsExactlyInAnyOrder("opener", "accepted");
    assertThat(names(listener.getSkippedTests())).containsExactly("rejected");
    assertThat(find(listener.getSkippedTests(), "rejected").getThrowable())
        .isInstanceOf(
            cancelInsteadOfReject
                ? TestNGFutureTask.CancelledBeforeStartException.class
                : RejectedExecutionException.class);
    assertThat(RejectedLifecycleSample.afterClassRuns()).isEqualTo(1);
    assertThat(RejectedLifecycleSample.EVENTS)
        .startsWith("accepted")
        .containsExactlyInAnyOrder("accepted", "after-shared-group", "after-class");
    // No method of rejected-group started, so nothing set it up and its teardown does not run.
    assertThat(RejectedLifecycleSample.afterGroupsRuns()).isZero();
  }

  /**
   * The before-class method of an instance holds the lock of the instance, and waits for a method
   * of another class. The pool rejects a method of the same instance in between. The skipped result
   * of that method is recorded at once, but its class teardown waits for the lock without stopping
   * the scheduler. So the pool still gets the worker of the other class, and the run goes on.
   */
  @Test(timeOut = 30_000)
  public void aRejectionBehindAHeldInstanceLockDoesNotStopTheScheduler() {
    LockedBeforeClassSample.reset();
    XmlSuite suite =
        createXmlSuite("suite", "test", LockedBeforeClassSample.class, ReleasingSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(3);
    TestNG testng = create(suite);
    AtomicBoolean heldWhenRejected = new AtomicBoolean();
    testng.setExecutorServiceFactory(
        new RejectingExecutorServiceFactory(
            () -> heldWhenRejected.set(LockedBeforeClassSample.awaitBeforeClassEntered()),
            "rejectedBehindTheLock"));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(heldWhenRejected)
        .as("the before-class method held the lock when the pool rejected the method")
        .isTrue();
    assertThat(listener.getConfigurationFailures()).isEmpty();
    assertThat(names(listener.getPassedTests())).containsExactlyInAnyOrder("holder", "release");
    assertThat(names(listener.getSkippedTests())).containsExactly("rejectedBehindTheLock");
    assertThat(LockedBeforeClassSample.afterClassRuns()).isEqualTo(1);
  }

  /**
   * A hundred methods of one instance are rejected while its before-class method holds the lock of
   * the instance. None of them waits for that lock, each gets its skipped result, and the class
   * teardown runs once.
   */
  @Test(timeOut = 30_000)
  public void manyRejectionsBehindAHeldInstanceLockAllComplete() {
    LockedBeforeClassSample.reset();
    XmlSuite suite =
        createXmlSuite("suite", "test", LockedBatchSample.class, ReleasingSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(3);
    TestNG testng = create(suite);
    String[] rejected =
        IntStream.range(0, LockedBatchSample.REJECTED)
            .mapToObj(i -> String.format("r%03d", i))
            .toArray(String[]::new);
    RejectingExecutorServiceFactory factory =
        new RejectingExecutorServiceFactory(
            LockedBeforeClassSample::awaitBeforeClassEntered, rejected);
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(LockedBatchSample.REJECTED);
    assertThat(listener.getConfigurationFailures()).isEmpty();
    assertThat(names(listener.getPassedTests()))
        .containsExactlyInAnyOrder("holder", "rejectedBehindTheLock", "release");
    assertThat(names(listener.getSkippedTests())).containsExactlyInAnyOrder(rejected);
    assertThat(LockedBeforeClassSample.afterClassRuns()).isEqualTo(1);
  }

  /**
   * A method that is rejected, or cancelled before it starts, leaves its group however many
   * invocations it has. The teardown of the group runs once, after the accepted method. That holds
   * whether the rejected method or the accepted one is the last of the group.
   */
  @Test(dataProvider = "repeatedRejections", timeOut = 30_000)
  public void aRejectedMethodWithSeveralInvocationsLeavesItsGroup(
      Class<?> sample, GroupCounters counters, boolean cancelInsteadOfReject) {
    counters.reset();
    XmlSuite suite = createXmlSuite("suite", "test", sample);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    testng.setExecutorServiceFactory(
        new RejectingExecutorServiceFactory(cancelInsteadOfReject, "rejected"));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests())).containsExactly("accepted");
    assertThat(names(listener.getSkippedTests())).containsExactly("rejected");
    assertThat(find(listener.getSkippedTests(), "rejected").getThrowable())
        .isInstanceOf(
            cancelInsteadOfReject
                ? TestNGFutureTask.CancelledBeforeStartException.class
                : RejectedExecutionException.class);
    assertThat(counters.beforeGroups).hasValue(1);
    assertThat(counters.afterGroups).as("teardown of the group").hasValue(1);
    assertThat(counters.events).containsExactly("accepted", "after-groups");
  }

  @DataProvider
  public Object[][] repeatedRejections() {
    return new Object[][] {
      {RejectedRepeatedLastSample.class, RejectedRepeatedLastSample.COUNTERS, false},
      {RejectedRepeatedLastSample.class, RejectedRepeatedLastSample.COUNTERS, true},
      {RejectedRepeatedFirstSample.class, RejectedRepeatedFirstSample.COUNTERS, false},
      {RejectedRepeatedFirstSample.class, RejectedRepeatedFirstSample.COUNTERS, true},
    };
  }

  /**
   * A group whose methods were all rejected never started: neither its setup nor its teardown runs.
   */
  @Test(timeOut = 30_000)
  public void aGroupWhoseMethodsAreAllRejectedGetsNoTeardown() {
    RejectedOnlyGroupSample.COUNTERS.reset();
    XmlSuite suite = createXmlSuite("suite", "test", RejectedOnlyGroupSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    testng.setExecutorServiceFactory(new RejectingExecutorServiceFactory("rejected"));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests())).containsExactly("accepted");
    assertThat(names(listener.getSkippedTests())).containsExactly("rejected");
    assertThat(RejectedOnlyGroupSample.COUNTERS.beforeGroups).hasValue(0);
    assertThat(RejectedOnlyGroupSample.COUNTERS.afterGroups).hasValue(0);
  }

  /**
   * TestNG does not create a lazy {@code @Factory} instance for a grouped method that never runs.
   */
  @Test(timeOut = 30_000)
  public void aRejectedGroupedMethodDoesNotCreateItsLazyInstance() {
    LazyGroupedFactorySample.CONSTRUCTED.clear();
    XmlSuite suite = createXmlSuite("suite", "test", LazyGroupedFactorySample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    RejectingExecutorServiceFactory factory = new RejectingExecutorServiceFactory("rejected");
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(2);
    assertThat(names(listener.getSkippedTests())).containsExactly("rejected", "rejected");
    assertThat(LazyGroupedFactorySample.CONSTRUCTED).isEmpty();
  }

  /**
   * One lazy {@code @Factory} instance opens the group, and the pool rejects the method of the
   * other instance. The group setup and teardown run once each. The rejection does not create the
   * other instance: with the group methods in another class, nothing creates it.
   */
  @Test(timeOut = 30_000)
  public void aRejectedLazyInstanceInAGroupThatAnotherInstanceOpenedRunsTheTeardownOnce() {
    LazyMixedGroupFactorySample.reset();
    XmlSuite suite =
        createXmlSuite(
            "suite", "test", LazyMixedGroupMembersSample.class, MixedGroupTeardownSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    RejectingExecutorServiceFactory factory =
        RejectingExecutorServiceFactory.afterTheFirst("member");
    testng.setExecutorServiceFactory(factory);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(factory.rejections()).isEqualTo(1);
    assertThat(names(listener.getPassedTests())).containsExactly("member");
    assertThat(names(listener.getSkippedTests())).containsExactly("member");
    assertThat(LazyMixedGroupFactorySample.EVENTS)
        .hasSize(3)
        .containsSubsequence("shared before-groups", "shared after-groups")
        .filteredOn(event -> event.startsWith("member "))
        .as("only the instance that ran is created")
        .hasSize(1);
  }

  /**
   * The same, with the group methods in the lazy class itself. The setup and the teardown of the
   * group run once each, whichever method of the group ends last. As without a rejection, the
   * teardown runs on the instance of the method that ends last, which the scheduler decides.
   */
  @Test(timeOut = 30_000)
  public void aRejectedLazyInstanceInItsOwnGroupRunsTheGroupMethodsOnce() {
    LazyMixedGroupFactorySample.reset();
    XmlSuite suite = createXmlSuite("suite", "test", LazyMixedGroupFactorySample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    testng.setExecutorServiceFactory(RejectingExecutorServiceFactory.afterTheFirst("t"));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(listener.getPassedTests()).hasSize(1);
    assertThat(listener.getSkippedTests())
        .singleElement()
        .satisfies(skipped -> assertThat(skipped.getMethod().getMethodName()).isEqualTo("t"));
    String ran = String.valueOf(listener.getPassedTests().get(0).getInstance());
    assertThat(LazyMixedGroupFactorySample.EVENTS)
        .filteredOn(event -> event.contains("-groups"))
        .hasSize(2)
        .startsWith("before-groups " + ran)
        .anySatisfy(event -> assertThat(event).startsWith("after-groups "));
  }

  private static Element reportedMethod(File outputDirectory, String name) {
    try {
      Document report =
          DocumentBuilderFactory.newInstance()
              .newDocumentBuilder()
              .parse(new File(outputDirectory, org.testng.reporters.RuntimeBehavior.FILE_NAME));
      NodeList methods = report.getElementsByTagName("test-method");
      for (int i = 0; i < methods.getLength(); i++) {
        Element method = (Element) methods.item(i);
        if (name.equals(method.getAttribute("name"))) {
          return method;
        }
      }
      throw new AssertionError("testng-results.xml has no test-method named " + name);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @DataProvider
  public Object[][] suiteLayouts() {
    return new Object[][] {{false, false}, {true, false}, {false, true}, {true, true}};
  }

  private static List<String> names(List<ITestResult> results) {
    return results.stream().map(ITestResult::getName).collect(Collectors.toList());
  }

  private static ITestResult find(List<ITestResult> results, String name) {
    return results.stream().filter(r -> r.getName().equals(name)).findFirst().orElseThrow();
  }
}
