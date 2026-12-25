package org.testng;

import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.testng.internal.IConfiguration;
import org.testng.internal.ObjectBag;
import org.testng.internal.Utils;
import org.testng.internal.concurrent.TestNGThreadFactory;
import org.testng.internal.concurrent.ThreadUtil;
import org.testng.internal.invokers.TestMethodWorker;
import org.testng.internal.thread.graph.GraphOrchestrator;
import org.testng.log4testng.Logger;
import org.testng.thread.IThreadWorkerFactory;
import org.testng.thread.IWorker;
import org.testng.xml.XmlTest;

/**
 * Runs the test methods of one {@code <test>} in parallel, in the order that a graph of the methods
 * allows.
 *
 * <p>{@link TestRunner} uses this class when the {@code <test>} runs its methods in parallel.
 */
class TestTaskExecutor {
  private final BlockingQueue<Runnable> queue;
  private final @Nullable Comparator<ITestNGMethod> comparator;
  private final IDynamicGraph<ITestNGMethod> graph;
  private final XmlTest xmlTest;
  private final IThreadWorkerFactory<ITestNGMethod> factory;
  private final IConfiguration configuration;

  private @Nullable ExecutorService service;
  private @Nullable GraphOrchestrator<ITestNGMethod> orchestrator;
  private boolean reUse;

  private static final Logger LOGGER = Logger.getLogger(TestTaskExecutor.class);

  /** How often the wait for the graph checks for progress. */
  private static final long PROGRESS_CHECK_MILLIS = 100;

  /**
   * How long the wait for the graph adds to the longest time-out before it stops for lack of
   * progress. A method that ends at its time-out has this time to report its result.
   */
  private static final long STALL_GRACE_MILLIS = 250;

  /**
   * Creates an executor. Call {@link #execute()} to start it.
   *
   * @param configuration the configuration that gives the factory for the thread pool.
   * @param xmlTest the {@code <test>} that gives the thread count.
   * @param factory the factory that creates the workers for the test methods.
   * @param queue the queue for the tasks of the thread pool.
   * @param graph the test methods, and the order in which they can run.
   * @param comparator sorts the methods that are free to run, or {@code null} to keep their order.
   */
  public TestTaskExecutor(
      IConfiguration configuration,
      XmlTest xmlTest,
      IThreadWorkerFactory<ITestNGMethod> factory,
      BlockingQueue<Runnable> queue,
      IDynamicGraph<ITestNGMethod> graph,
      @Nullable Comparator<ITestNGMethod> comparator) {
    this.configuration = configuration;
    this.xmlTest = xmlTest;
    this.factory = factory;
    this.queue = queue;
    this.graph = graph;
    this.comparator = comparator;
  }

  /**
   * Starts the thread pool, and starts the test methods that can run first. This method does not
   * wait.
   *
   * <p>When the suite uses the global thread pool, the {@code <test>} tags of the suite share one
   * pool. Otherwise, this method creates a pool for this {@code <test>}.
   */
  public void execute() {
    String name = "test-" + xmlTest.getName();
    int threadCount = Math.max(xmlTest.getThreadCount(), 1);
    this.reUse = xmlTest.getSuite().useGlobalThreadPool();
    if (this.reUse) {
      // One shared pool runs the test methods and the parallel invocations of their data
      // providers. IExecutorServiceFactory#createGlobalThreadPool creates it, and by default it is
      // a ForkJoinPool. The worker of a data-driven method puts the tasks for its data rows into
      // this same pool, and then waits for them. In a ForkJoinPool, the waiting worker runs those
      // tasks itself (work-stealing). In another pool, the run could slow down or stop in a
      // deadlock. See GITHUB-3242.
      String threadNamePrefix = ThreadUtil.THREAD_NAME + "-" + name;
      Supplier<Object> supplier =
          () ->
              configuration
                  .getExecutorServiceFactory()
                  .createGlobalThreadPool(threadCount, threadNamePrefix);
      ObjectBag bag = ObjectBag.getInstance(xmlTest.getSuite());
      service = (ExecutorService) bag.createIfRequired(ExecutorService.class, supplier);
    } else {
      service =
          configuration
              .getExecutorServiceFactory()
              .create(
                  threadCount,
                  threadCount,
                  0,
                  TimeUnit.MILLISECONDS,
                  queue,
                  new TestNGThreadFactory(name));
    }
    // Do not shut down the shared global pool (reUse) when the graph of this <test> finishes. The
    // graphs of other <test> tags can still use it. See GITHUB-3242.
    // A worker that the pool rejects never runs. Report its methods as skipped, with the
    // rejection as the cause, before a dependent method can start. Then the dependent method sees
    // an upstream method that did not pass, and TestNG skips it too. The report runs without the
    // lock of the orchestrator, and the graph finishes after it.
    orchestrator =
        new GraphOrchestrator<>(
            service, factory, graph, comparator, !reUse, TestTaskExecutor::reportNotStarted);
    if (factory instanceof TestRunner) {
      ((TestRunner) factory).markProgress();
    }
    orchestrator.run();
  }

  private static void reportNotStarted(IWorker<ITestNGMethod> worker, Throwable cause) {
    if (worker instanceof TestMethodWorker) {
      ((TestMethodWorker) worker).reportNotStarted(cause);
    }
  }

  /**
   * Waits until every test method finishes. Then logs the error of each worker that ended on an
   * exception.
   *
   * <p>The wait has no deadline of its own. Each test method inherits the XML time-out of its
   * {@code <test>}, and a method that runs out of it gets a failure with a {@code
   * ThreadTimeoutException}. A second deadline on the whole {@code <test>} ran out at the same time
   * and dropped that result. See GITHUB-3787.
   *
   * <p>The wait stops early when no invocation and no configuration method starts or ends for
   * longer than the longest time-out of the test methods. A method that ignores the interruption at
   * the end of its time-out, or a method that waits for one, then holds the graph. Each invocation
   * with no result gets one, and the run fails. When a test method has no time-out, the wait has no
   * such limit.
   *
   * <p>A pool of this {@code <test>} shuts down after the wait, even when a listener throws. The
   * shared global pool keeps running for the other {@code <test>} tags.
   */
  public void awaitCompletion() {
    Utils.log("TestTaskExecutor", 2, "Starting executor test " + xmlTest.getName() + ".");
    TestRunner runner = factory instanceof TestRunner ? (TestRunner) factory : null;
    try {
      while (!awaitSlice()) {
        if (runner != null && stopIfStalled(runner)) {
          break;
        }
      }
    } catch (InterruptedException handled) {
      LOGGER.error(handled.getMessage(), handled);
      Thread.currentThread().interrupt();
      // The <test> stops, for example because the suite time-out under parallel="tests" ran out.
      // Stop its methods too. Cancel the work of this graph only: a shared global pool keeps
      // running for the other <test> tags. A pool of this <test> is shut down at once.
      Objects.requireNonNull(orchestrator, "execute() has started the graph").cancel();
    } finally {
      if (!reUse) {
        Objects.requireNonNull(service, "execute() has started the pool").shutdownNow();
      }
      reportWorkerFailures();
    }
  }

  /**
   * Gives the missing results and returns {@code true} when the {@code <test>} made no progress for
   * longer than its limit. The limit is read on each check, because code can raise the time-out of
   * a method while the graph runs.
   *
   * <p>A listener that throws for one of the new results is logged, as on the worker threads, so
   * that the run goes on to the next {@code <test>} and to the reports. See GITHUB-3243.
   */
  private boolean stopIfStalled(TestRunner runner) {
    long limit = runner.stallLimitMillis();
    if (limit <= 0) {
      return false;
    }
    int created;
    try {
      created = runner.addTimeoutResultsIfStalled(limit + STALL_GRACE_MILLIS);
    } catch (RuntimeException listenerFailure) {
      LOGGER.error(
          "A listener of test " + xmlTest.getName() + " threw for a time-out result",
          listenerFailure);
      created = 1;
    }
    if (created < 0) {
      return false;
    }
    String cause =
        created > 0
            ? "a method ignored the end of its time-out"
            : "each test method has its result, but code such as a listener still runs";
    LOGGER.error(
        "The <test> "
            + xmlTest.getName()
            + " made no progress for "
            + (limit + STALL_GRACE_MILLIS)
            + " ms: "
            + cause
            + ". The run fails.");
    return true;
  }

  /**
   * Waits a short time for the graph.
   *
   * @return {@code true} when every test method finished.
   */
  private boolean awaitSlice() throws InterruptedException {
    // Wait for the graph of this <test>, not for the pool to terminate. A pool can ignore
    // shutdown(), as ForkJoinPool.commonPool() does. With the shared global pool, the other <test>
    // tags still use it, and ObjectBag.cleanup() shuts it down once, at the end of the run.
    return Objects.requireNonNull(orchestrator, "execute() has started the graph")
        .awaitCompletion(PROGRESS_CHECK_MILLIS, TimeUnit.MILLISECONDS);
  }

  /**
   * Logs the error of each worker that ended on an exception.
   *
   * <p>The orchestrator marks such a worker as finished, so that the graph can go on. After that,
   * nothing can tell it from a worker that ended cleanly. Without this log, you would need a
   * debugger to find the cause. A listener that throws is the usual cause. See GITHUB-3243.
   */
  private void reportWorkerFailures() {
    if (orchestrator == null) {
      return;
    }
    for (Throwable failure : orchestrator.getFailures()) {
      LOGGER.error("A worker of test " + xmlTest.getName() + " ended on an exception", failure);
    }
  }
}
