package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.testng.ISuite;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.reporters.samples.FailingAfterSuiteSample;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/** What the JUnit XML listener writes, and what it does when producing its report fails. */
public class JUnitXMLReporterTest {

  @Test(description = "GITHUB-3827: one instance that several tests share reports each one apart")
  public void aSharedInstanceWritesEachResultToTheReportOfItsOwnTest() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();

    // The order of parallel="tests" with a listener from -listener: T1 has results when T2
    // finishes, and T1 finishes last.
    reporter.onConfigurationFailure(result(t1, "setUp", false, ITestResult.FAILURE));
    reporter.onTestSuccess(result(t1, "aFast", true, ITestResult.SUCCESS));
    reporter.onTestFailure(result(t2, "bOne", true, ITestResult.FAILURE));
    reporter.onFinish(t2);
    reporter.onTestSuccess(result(t1, "aSlow", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);

    String first = new String(Files.readAllBytes(dir.resolve("T1.xml")), StandardCharsets.UTF_8);
    String second = new String(Files.readAllBytes(dir.resolve("T2.xml")), StandardCharsets.UTF_8);
    assertThat(first)
        .contains("name=\"setUp\"", "name=\"aFast\"", "name=\"aSlow\"")
        .contains("tests=\"2\"", "failures=\"0\"")
        .doesNotContain("name=\"bOne\"");
    assertThat(second)
        .contains("name=\"bOne\"", "tests=\"1\"", "failures=\"1\"")
        .doesNotContain("name=\"setUp\"", "name=\"aFast\"", "name=\"aSlow\"");
  }

  @Test(
      description =
          "GITHUB-3827: a late result of a test goes to the report of that test, which is written"
              + " again, and not to the report of a test that is still running")
  public void aLateResultOfATestGoesToItsOwnReportAndNotToTheNextOne() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t1);
    reporter.onStart(t2);

    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);
    // A result of T1 that comes after its report, while T2 still runs.
    reporter.onTestFailure(result(t1, "aLate", true, ITestResult.FAILURE));
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    assertThat(read(dir, "T1.xml"))
        .contains("name=\"aTest\"", "name=\"aLate\"", "tests=\"2\"", "failures=\"1\"");
    assertThat(read(dir, "T2.xml"))
        .contains("name=\"bTest\"", "tests=\"1\"", "failures=\"0\"")
        .doesNotContain("name=\"aLate\"");
    // Written again to the same file, not to a new name.
    assertThat(fileNames(dir)).containsExactlyInAnyOrder("T1.xml", "T2.xml");
  }

  @Test(
      description =
          "GITHUB-3827: a late result of the last test, with no onFinish after it, is not lost")
  public void aLateResultOfTheLastTestIsWrittenToItsReport() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t1);
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);

    reporter.onConfigurationFailure(result(t1, "tearDownClass", false, ITestResult.FAILURE));

    assertThat(read(dir, "T1.xml")).contains("name=\"aTest\"", "name=\"tearDownClass\"");
    assertThat(fileNames(dir)).containsExactly("T1.xml");
  }

  @Test(
      description =
          "GITHUB-3827: a late result of an @AfterSuite method goes to the next report while"
              + " another test runs")
  public void aLateSuiteResultGoesToTheNextReportWhileAnotherTestRuns() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t1);
    reporter.onStart(t2);

    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);
    reporter.onConfigurationFailure(suiteResult(t1, "tearDownSuite", ITestResult.FAILURE));
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    assertThat(read(dir, "T1.xml")).contains("name=\"aTest\"").doesNotContain("tearDownSuite");
    assertThat(read(dir, "T2.xml"))
        .contains("name=\"@AfterSuite tearDownSuite\"", "name=\"bTest\"");
  }

  @Test(
      description =
          "GITHUB-3827: a late result of an @AfterSuite method, with no test running and no onFinish"
              + " after it, goes to the report of the test it came for")
  public void aLateSuiteResultWithNoTestRunningGoesToTheReportOfItsTest() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t1);
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);
    reporter.onStart(t2);
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    // TestNG runs the @AfterSuite methods after every test, with the context of the last one.
    reporter.onConfigurationFailure(suiteResult(t2, "tearDownSuite", ITestResult.FAILURE));

    assertThat(read(dir, "T1.xml")).contains("name=\"aTest\"").doesNotContain("tearDownSuite");
    assertThat(read(dir, "T2.xml"))
        .contains("name=\"bTest\"", "name=\"@AfterSuite tearDownSuite\"");
    assertThat(fileNames(dir)).containsExactlyInAnyOrder("T1.xml", "T2.xml");
  }

  @Test(
      description =
          "GITHUB-3827: two reports that are written at once do not both take a result for the next"
              + " report")
  public void aResultForTheNextReportGoesToOnlyOneOfTwoReportsWrittenAtOnce() throws Exception {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    ITestContext t3 = context("T3", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onTestSuccess(result(t3, "cTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t1);
    // A failed @AfterSuite method of T1 while T2 and T3 run, which goes to the next report.
    reporter.onConfigurationFailure(suiteResult(t1, "tearDownSuite", ITestResult.FAILURE));

    // T2 and T3 finish at the same time: the report of T2 is held while it is being written, and
    // T3 writes its report in the meantime.
    CountDownLatch writing = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    holdTheWriteOf(t2, dir, writing, release);
    ExecutorService executor = Executors.newSingleThreadExecutor();
    try {
      Future<?> finishOfT2 = executor.submit(() -> reporter.onFinish(t2));
      assertThat(writing.await(10, TimeUnit.SECONDS)).isTrue();
      reporter.onFinish(t3);
      release.countDown();
      finishOfT2.get(10, TimeUnit.SECONDS);
    } finally {
      release.countDown();
      executor.shutdownNow();
    }

    String first = read(dir, "T1.xml");
    String second = read(dir, "T2.xml");
    String third = read(dir, "T3.xml");
    assertThat(first).contains("name=\"aTest\"").doesNotContain("tearDownSuite");
    assertThat(second).contains("name=\"@AfterSuite tearDownSuite\"", "name=\"bTest\"");
    assertThat(third).contains("name=\"cTest\"").doesNotContain("tearDownSuite");
  }

  @Test(
      description =
          "GITHUB-3827: a late result that comes while the report of its test is written waits for"
              + " that write and is written to the same report after it")
  public void aLateResultThatComesWhileTheReportOfItsTestIsWrittenIsWrittenAfterIt()
      throws Exception {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t1);
    reporter.onStart(t2);
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));

    CountDownLatch writing = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    holdTheWriteOf(t1, dir, writing, release);
    Thread finishOfT1 = new Thread(() -> reporter.onFinish(t1), "finish of T1");
    Thread lateResult =
        new Thread(
            () -> reporter.onTestFailure(result(t1, "aLate", true, ITestResult.FAILURE)),
            "late result of T1");
    try {
      finishOfT1.start();
      assertThat(writing.await(10, TimeUnit.SECONDS)).isTrue();
      // The first write of T1 holds a copy without the late result, so the late result must wait
      // for it and write the report again.
      lateResult.start();
      awaitBlocked(lateResult);
    } finally {
      release.countDown();
    }
    finishOfT1.join(10_000);
    lateResult.join(10_000);
    assertThat(finishOfT1.isAlive()).isFalse();
    assertThat(lateResult.isAlive()).isFalse();
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    String first = read(dir, "T1.xml");
    assertThat(first).contains("name=\"aTest\"", "tests=\"2\"", "failures=\"1\"");
    assertThat(first.split("name=\"aLate\"", -1)).hasSize(2);
    assertThat(read(dir, "T2.xml")).contains("name=\"bTest\"").doesNotContain("aLate");
    assertThat(fileNames(dir)).containsExactlyInAnyOrder("T1.xml", "T2.xml");
  }

  @Test(
      description =
          "GITHUB-3827: a result that comes for a test while onFinish takes its report waits for the"
              + " take and goes to the report of its test exactly once")
  public void aResultThatComesDuringTheTakeOfTheReportOfItsTestGoesToThatReportOnce()
      throws Exception {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    HeldContext held = new HeldContext(context("T1", dir));
    ITestContext t1 = held.proxy;
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t2);
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));

    // onFinish of T1 is held in the middle of taking its results: the first use of the context
    // as a key while the take runs.
    held.arm();
    Thread finishOfT1 = new Thread(() -> reporter.onFinish(t1), "finish of T1");
    finishOfT1.start();
    assertThat(held.entered.await(10, TimeUnit.SECONDS)).isTrue();
    // A result of T1 comes now. It must wait for the take to end.
    Thread lateResult =
        new Thread(
            () -> reporter.onTestFailure(result(t1, "aLate", true, ITestResult.FAILURE)),
            "late result of T1");
    lateResult.start();
    try {
      awaitBlocked(lateResult);
    } finally {
      held.release.countDown();
    }
    finishOfT1.join(10_000);
    lateResult.join(10_000);
    assertThat(finishOfT1.isAlive()).isFalse();
    assertThat(lateResult.isAlive()).isFalse();
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    String first = read(dir, "T1.xml");
    assertThat(first).contains("name=\"aTest\"", "failures=\"1\"");
    assertThat(first.split("name=\"aLate\"", -1)).hasSize(2);
    assertThat(read(dir, "T2.xml")).contains("name=\"bTest\"").doesNotContain("aLate");
  }

  @Test(
      description =
          "GITHUB-3827: a result that reads its test before onFinish takes the report of that test"
              + " and is stored after it goes to the report of its test")
  public void aResultThatIsStoredJustAfterTheTakeOfTheReportOfItsTestGoesToThatReport()
      throws Exception {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    reporter.onStart(t2);
    reporter.onTestSuccess(result(t1, "aTest", true, ITestResult.SUCCESS));

    // The callback of a late result has read its test, and is held before it stores the result.
    ITestResult late = result(t1, "aLate", true, ITestResult.FAILURE);
    CountDownLatch reading = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    doAnswer(
            invocation -> {
              reading.countDown();
              if (!release.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("The test did not release the callback");
              }
              return t1;
            })
        .when(late)
        .getTestContext();
    Thread lateResult = new Thread(() -> reporter.onTestFailure(late), "late result");
    lateResult.start();
    try {
      assertThat(reading.await(10, TimeUnit.SECONDS)).isTrue();
      reporter.onFinish(t1);
    } finally {
      release.countDown();
    }
    lateResult.join(10_000);
    assertThat(lateResult.isAlive()).isFalse();
    reporter.onTestSuccess(result(t2, "bTest", true, ITestResult.SUCCESS));
    reporter.onFinish(t2);

    assertThat(read(dir, "T1.xml")).contains("name=\"aTest\"", "name=\"aLate\"");
    assertThat(read(dir, "T2.xml")).contains("name=\"bTest\"").doesNotContain("aLate");
  }

  private static String read(Path dir, String file) throws IOException {
    return new String(Files.readAllBytes(dir.resolve(file)), StandardCharsets.UTF_8);
  }

  private static List<String> fileNames(Path dir) throws IOException {
    try (Stream<Path> files = Files.list(dir)) {
      return files.map(file -> file.getFileName().toString()).collect(Collectors.toList());
    }
  }

  /** Waits until a thread waits for a monitor, such as the lock of the results. */
  private static void awaitBlocked(Thread thread) throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (thread.getState() != Thread.State.BLOCKED) {
      if (System.nanoTime() > deadline) {
        throw new AssertionError(
            thread.getName() + " did not wait for the lock: " + thread.getState());
      }
      Thread.sleep(1);
    }
  }

  /**
   * A test context whose hashCode, once armed, holds its first caller until {@code release} opens.
   * A map or set of the reporter calls it when it uses the context as a key. A mock cannot stub
   * hashCode, so a proxy delegates every other method to a mock.
   */
  private static final class HeldContext {
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicBoolean armed = new AtomicBoolean();
    private final ITestContext proxy;

    // A proxy is equal only to itself, as the mock it stands for.
    @SuppressWarnings("ReferenceEquality")
    private HeldContext(ITestContext delegate) {
      proxy =
          (ITestContext)
              Proxy.newProxyInstance(
                  ITestContext.class.getClassLoader(),
                  new Class<?>[] {ITestContext.class},
                  (self, method, args) -> {
                    switch (method.getName()) {
                      case "hashCode":
                        if (armed.compareAndSet(true, false)) {
                          entered.countDown();
                          if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("The test did not release the take");
                          }
                        }
                        return System.identityHashCode(self);
                      case "equals":
                        return self == args[0];
                      case "toString":
                        return "HeldContext";
                      default:
                        try {
                          return method.invoke(delegate, args);
                        } catch (InvocationTargetException e) {
                          throw e.getCause();
                        }
                    }
                  });
    }

    private void arm() {
      armed.set(true);
    }
  }

  /**
   * Holds the first write of the report of a test until {@code release} opens. The report asks for
   * the output directory once its document is built, before it writes the file.
   */
  private static void holdTheWriteOf(
      ITestContext context, Path outputDirectory, CountDownLatch writing, CountDownLatch release) {
    AtomicBoolean held = new AtomicBoolean();
    doAnswer(
            invocation -> {
              if (held.compareAndSet(false, true)) {
                writing.countDown();
                if (!release.await(10, TimeUnit.SECONDS)) {
                  throw new IllegalStateException("The test did not release the write");
                }
              }
              return outputDirectory.toString();
            })
        .when(context)
        .getOutputDirectory();
  }

  private static ITestContext context(String name, Path outputDirectory) {
    ISuite suite = mock(ISuite.class);
    when(suite.getName()).thenReturn("S");
    ITestContext context = mock(ITestContext.class);
    when(context.getName()).thenReturn(name);
    when(context.getSuite()).thenReturn(suite);
    when(context.getExcludedMethods()).thenReturn(Collections.emptyList());
    when(context.getAllTestMethods()).thenReturn(new ITestNGMethod[0]);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(context.getOutputDirectory()).thenReturn(outputDirectory.toString());
    return context;
  }

  private static ITestResult result(ITestContext context, String name, boolean test, int status) {
    ITestNGMethod method = mock(ITestNGMethod.class);
    when(method.getMethodName()).thenReturn(name);
    when(method.isTest()).thenReturn(test);
    doReturn(JUnitXMLReporterTest.class).when(method).getRealClass();
    ITestResult result = mock(ITestResult.class);
    when(result.getTestContext()).thenReturn(context);
    when(result.getMethod()).thenReturn(method);
    when(result.getName()).thenReturn(name);
    when(result.getStatus()).thenReturn(status);
    return result;
  }

  /** The result of an {@code @AfterSuite} method that TestNG gives the context of a test. */
  private static ITestResult suiteResult(ITestContext context, String name, int status) {
    ITestResult result = result(context, name, false, status);
    when(result.getMethod().isAfterSuiteConfiguration()).thenReturn(true);
    return result;
  }

  @Test(
      description =
          "GITHUB-3827: the end of the run releases the reports of the finished tests, so that an"
              + " instance used again does not keep them")
  public void theEndOfTheRunReleasesTheReportsOfTheFinishedTests() throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    ITestContext t1 = context("T1", dir);
    ITestContext t2 = context("T2", dir);
    JUnitXMLReporter reporter = new JUnitXMLReporter();
    for (ITestContext context : new ITestContext[] {t1, t2}) {
      reporter.onStart(context);
      reporter.onTestSuccess(result(context, "a" + context.getName(), true, ITestResult.SUCCESS));
      reporter.onFinish(context);
    }
    // Until the run ends, a late result still goes to the report of its test.
    reporter.onConfigurationFailure(result(t1, "tearDownClass", false, ITestResult.FAILURE));
    assertThat(read(dir, "T1.xml")).contains("name=\"aT1\"", "name=\"tearDownClass\"");
    assertThat(reporter.keptReportCount()).isEqualTo(2);

    reporter.onExecutionFinish();

    assertThat(reporter.keptReportCount()).isZero();
  }

  @DataProvider
  public static Object[][] sharedInstances() {
    // With the default listeners on, TestNG keeps one test listener of each class in a <test>, and
    // the instance that it adds there hides a shared instance of the same class. A subclass is not
    // hidden.
    return new Object[][] {{false, new JUnitXMLReporter()}, {true, new JUnitXMLReporter() {}}};
  }

  @Test(
      dataProvider = "sharedInstances",
      description =
          "GITHUB-3827: a shared instance keeps no report after the run, with and without the"
              + " default listeners, and writes the late @AfterSuite result")
  public void aSharedInstanceKeepsNoReportAfterTheRun(
      boolean useDefaultListeners, JUnitXMLReporter reporter) throws IOException {
    Path dir = Files.createTempDirectory("testng-junit-xml-");
    XmlSuite xmlSuite = new XmlSuite();
    xmlSuite.setName("shared");
    for (String name : new String[] {"T1", "T2"}) {
      XmlTest xmlTest = new XmlTest(xmlSuite);
      xmlTest.setName(name);
      xmlTest.setXmlClasses(Collections.singletonList(new XmlClass(FailingAfterSuiteSample.class)));
    }
    TestNG testng = new TestNG();
    testng.setUseDefaultListeners(useDefaultListeners);
    testng.setOutputDirectory(dir.toString());
    testng.setXmlSuites(Collections.singletonList(xmlSuite));
    testng.addListener(reporter);

    testng.run();

    assertThat(reporter.keptReportCount()).isZero();
    if (useDefaultListeners) {
      // The instance that TestNG adds to each <test> then writes the same file names.
      return;
    }
    String reports;
    try (Stream<Path> files = Files.list(dir.resolve("shared"))) {
      reports =
          files
              .filter(file -> file.toString().endsWith(".xml"))
              .map(JUnitXMLReporterTest::readFile)
              .collect(Collectors.joining());
    }
    assertThat(reports).contains("tearDownSuite");
  }

  private static String readFile(Path file) {
    try {
      return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test(description = "An Error while the report is produced costs the report, not the run")
  public void anErrorWhileProducingTheReportIsReportedAndNotRaised() {
    // This class is a listener, which TestRunner calls with nothing around it, so anything raised
    // out of generateReport ends the run -- and the catch there named RuntimeException, which an
    // OutOfMemoryError from toXML() is not.
    //
    // The Error is raised on the one argument of the write that the context supplies, because it
    // is evaluated inside the same try as toXML() and it is the seam a test can reach. It is the
    // first argument, so nothing after it -- the file name, the document -- is ever asked for.
    ITestContext context = mock(ITestContext.class);
    when(context.getName()).thenReturn("erroring");
    when(context.getExcludedMethods()).thenReturn(Collections.emptyList());
    when(context.getAllTestMethods()).thenReturn(new ITestNGMethod[0]);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(context.getOutputDirectory()).thenThrow(new OutOfMemoryError("Java heap space"));
    JUnitXMLReporter reporter = new JUnitXMLReporter();

    // The report is logged as lost, not asserted on here: the test logger caches its stream at
    // start-up, so nothing in-process can read it back. BrokenSpillTest reads the message from a
    // child JVM's output, which is what covers that half.
    assertThatCode(() -> reporter.generateReport(context)).doesNotThrowAnyException();
  }
}
