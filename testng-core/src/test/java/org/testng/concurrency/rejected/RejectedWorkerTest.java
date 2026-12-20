package org.testng.concurrency.rejected;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;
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

  /** When the pool rejects each suite, nothing runs. The run fails: it does not end with 8. */
  @Test(timeOut = 30_000)
  public void aRunWhoseSuitesAreAllRejectedFails() {
    XmlSuite first = createXmlSuite("first", "first-test", PassingSample.class);
    XmlSuite second = createXmlSuite("second", "second-test", PassingSample.class);
    TestNG testng = create(first, second);
    testng.setSuiteThreadPoolSize(2);
    RejectingExecutorServiceFactory factory =
        new RejectingExecutorServiceFactory(false, "first", "second");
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
   * A worker that is rejected still retires its methods from class completion and group
   * bookkeeping, so the class teardown and after-groups configuration of the other method run.
   */
  @Test(timeOut = 30_000)
  public void aRejectedMethodCompletesClassAndGroupBookkeeping() {
    RejectedLifecycleSample.reset();
    XmlSuite suite = createXmlSuite("suite", "test", RejectedLifecycleSample.class);
    suite.setParallel(XmlSuite.ParallelMode.METHODS);
    suite.setThreadCount(2);
    TestNG testng = create(suite);
    testng.setExecutorServiceFactory(new RejectingExecutorServiceFactory(false, "rejected"));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(listener.getPassedTests())
        .singleElement()
        .satisfies(result -> assertThat(result.getName()).isEqualTo("accepted"));
    assertThat(names(listener.getSkippedTests())).containsExactly("rejected");
    assertThat(RejectedLifecycleSample.afterClassRan()).isTrue();
    assertThat(RejectedLifecycleSample.afterGroupsRan()).isTrue();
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
