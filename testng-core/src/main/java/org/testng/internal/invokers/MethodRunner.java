package org.testng.internal.invokers;

import static java.util.concurrent.CompletableFuture.allOf;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.IParameterResolver;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.collections.CollectionUtils;
import org.testng.internal.IConfiguration;
import org.testng.internal.ObjectBag;
import org.testng.internal.Parameters;
import org.testng.internal.concurrent.Async;
import org.testng.internal.concurrent.TestNGThreadFactory;
import org.testng.internal.concurrent.ThreadUtil;
import org.testng.internal.invokers.ITestInvoker.FailureContext;
import org.testng.internal.parameters.MethodMatcherException;
import org.testng.xml.XmlSuite;

/** The default {@link IMethodRunner}. */
public class MethodRunner implements IMethodRunner {

  @Override
  public List<ITestResult> runInSequence(
      TestMethodArguments arguments,
      ITestInvoker testInvoker,
      ITestContext context,
      AtomicInteger invocationCount,
      FailureContext failure,
      Iterator<Object @Nullable []> allParamValues,
      boolean skipFailedInvocationCounts) {
    List<ITestResult> result = new ArrayList<>();
    // The caller keeps this context for the next invocations of the method. So each failure of
    // this invocation must go into it, the failures of a retry too.
    FailureContext owner = failure;
    // Read once: the accessor sorts the resolvers, and every row would otherwise re-sort them.
    Collection<IParameterResolver> resolvers = testInvoker.getParameterResolvers();
    int parametersIndex = 0;
    for (Object @Nullable [] next : CollectionUtils.asIterable(allParamValues)) {
      if (next == null) {
        // A null row is a skipped position. It still takes an index.
        parametersIndex++;
        continue;
      }
      Object[] row = next;
      Object[] parameterValues;
      try {
        parameterValues =
            Parameters.injectParameters(row, arguments.getTestMethod(), context, resolvers);
      } catch (MethodMatcherException mismatch) {
        // A sequential provider still stops at the first row that does not fit.
        throw mismatch;
      } catch (TestNGException resolverFailed) {
        // A resolver that throws fails this row. The later rows still run.
        result.add(
            testInvoker.failRowThatDoesNotFit(arguments.getTestMethod(), row, resolverFailed));
        parametersIndex++;
        continue;
      }

      List<ITestResult> tmpResults = new ArrayList<>();
      int tmpResultsIndex = -1;
      TestMethodArguments tmArguments =
          new TestMethodArguments.Builder()
              .usingArguments(arguments)
              .withParameterValues(parameterValues)
              .withParametersIndex(parametersIndex)
              .build();
      try {
        ITestResult tmpResult =
            testInvoker.invokeTestMethod(tmArguments, context.getSuite().getXmlSuite(), failure);
        tmpResults.add(tmpResult);
        tmpResultsIndex++;
      } finally {
        boolean lastSuccess = false;
        if (tmpResultsIndex >= 0) {
          lastSuccess = tmpResults.get(tmpResultsIndex).getStatus() == ITestResult.SUCCESS;
        }
        if (failure.instances.isEmpty() || lastSuccess) {
          result.addAll(tmpResults);
        } else {
          List<ITestResult> retryResults = new ArrayList<>();
          FailureContext retried =
              testInvoker.retryFailed(tmArguments, retryResults, failure.count.get(), context);
          owner.count.set(retried.count.get());
          // The retry consumed the instances that asked for it. The caller keeps this context for
          // the next invocations of the method, and an instance left in it would make a later
          // invocation run again although the retry analyzer refused it. See GITHUB-3908.
          owner.instances.clear();
          // The rows that follow count in the context of the caller too, not in the context of the
          // retry. So their failures count for the next invocations.
          failure = owner.withoutInstances();
          result.addAll(retryResults);
        }

        // After a failure, cancel the invocations of invocationCount that remain, when the method
        // or the <test> asks for it.
        result.addAll(
            testInvoker.cancelRemainingInvocations(
                tmArguments.getTestMethod(),
                invocationCount,
                failure.count.get(),
                skipFailedInvocationCounts,
                parameterValues,
                System.currentTimeMillis()));
      } // end finally
      parametersIndex++;
    }
    return result;
  }

  @Override
  public List<ITestResult> runInParallel(
      TestMethodArguments arguments,
      ITestInvoker testInvoker,
      ITestContext context,
      AtomicInteger invocationCount,
      FailureContext failure,
      Iterator<Object @Nullable []> allParamValues,
      boolean skipFailedInvocationCounts) {
    XmlSuite suite = context.getSuite().getXmlSuite();
    ObjectBag objectBag = ObjectBag.getInstance(context.getSuite());
    boolean reUse = suite.isShareThreadPoolForDataProviders() || suite.useGlobalThreadPool();

    ExecutorService service = getOrCreate(reUse, suite, objectBag, testInvoker.getConfiguration());

    List<TestMethodWithDataProviderMethodWorker> workers = new ArrayList<>();
    // Read once: the accessor sorts the resolvers, and every row would otherwise re-sort them.
    Collection<IParameterResolver> resolvers = testInvoker.getParameterResolvers();
    int parametersIndex = 0;
    for (Object @Nullable [] next : CollectionUtils.asIterable(allParamValues)) {
      if (next == null) {
        // A null row is a skipped position. It still takes an index.
        parametersIndex++;
        continue;
      }
      // The worker matches the row, and resolves the parameters that a resolver owns. It does so on
      // the thread that calls the method. Here, all the rows would be built at once.
      Object[] row = next;
      workers.add(
          new TestMethodWithDataProviderMethodWorker(
              testInvoker,
              arguments.getTestMethod(),
              parametersIndex,
              row,
              () -> Parameters.injectParameters(row, arguments.getTestMethod(), context, resolvers),
              arguments.getInstance(),
              arguments.getParameters(),
              arguments.getTestClass(),
              arguments.getBeforeMethods(),
              arguments.getAfterMethods(),
              arguments.getGroupMethods(),
              context,
              skipFailedInvocationCounts,
              invocationCount,
              failure.count.get(),
              failure.counter));
      // Each row takes the next index. See the testng387 test.
      parametersIndex += 1;
    }

    try {
      if (service instanceof ForkJoinPool) {
        return runWithWorkStealing((ForkJoinPool) service, workers);
      }
      return runAsync(service, workers);
    } finally {
      if (!reUse) {
        service.shutdown();
      }
    }
  }

  /**
   * Runs the rows on a {@link ForkJoinPool}, such as the global pool. The test method can run on a
   * worker of the same pool, as with the global pool and a parallel {@code <test>}. Then, while it
   * waits for the {@link ForkJoinTask} of each row, the worker can run rows that are still waiting.
   * So the threads that data-driven test methods hold can also do work. See GITHUB-3242.
   */
  private static List<ITestResult> runWithWorkStealing(
      ForkJoinPool pool, List<TestMethodWithDataProviderMethodWorker> workers) {
    List<ForkJoinTask<List<ITestResult>>> tasks = new ArrayList<>(workers.size());
    for (TestMethodWithDataProviderMethodWorker worker : workers) {
      tasks.add(pool.submit(worker));
    }
    // First, wait for each row to finish. quietlyJoin() waits, and runs other rows in the meantime,
    // but does not throw. So a failed row does not stop the wait for the others. After this loop,
    // no row still runs. The path for the other pools waits for each row too. See GITHUB-3242.
    //
    // Join the newest row first. The rows are in the queue of this worker, and the other workers
    // take rows from its oldest end. When this worker joins the oldest row first, the ForkJoinPool
    // of JDK 17 removes it from that end, and moves each later row down one slot. During that
    // move, a worker that wakes up to take a row can see an empty queue and go back to sleep.
    // Nothing wakes it again, so this worker runs each row alone. A join from the newest end does
    // not touch the slots that the other workers read. See GITHUB-3440.
    for (int i = tasks.size() - 1; i >= 0; i--) {
      tasks.get(i).quietlyJoin();
    }
    // Each row has finished. Collect the results. Here join() only reports the outcome of a
    // finished row: it returns the result, or throws the failure of the row. No other row still
    // runs.
    List<ITestResult> results = new ArrayList<>();
    for (ForkJoinTask<List<ITestResult>> task : tasks) {
      results.addAll(task.join());
    }
    return results;
  }

  /**
   * Runs the rows on an {@link ExecutorService} that is not a {@link ForkJoinPool}. Usually this is
   * the data provider thread pool. It can also be a global pool that a custom {@code
   * IExecutorServiceFactory} creates.
   */
  private static List<ITestResult> runAsync(
      ExecutorService service, List<TestMethodWithDataProviderMethodWorker> workers) {
    List<CompletableFuture<List<ITestResult>>> all = new ArrayList<>(workers.size());
    for (TestMethodWithDataProviderMethodWorker worker : workers) {
      all.add(Async.run(worker, service));
    }

    // Wait for the rows to finish. Then collect their results in the order of the rows.
    CompletableFuture<Void> combined = allOf(all.toArray(new CompletableFuture[0]));
    return combined
        .thenApply(
            ignored ->
                all.stream()
                    .map(CompletableFuture::join)
                    .flatMap(Collection::stream)
                    .collect(Collectors.toList()))
        .join();
  }

  private static ExecutorService getOrCreate(
      boolean reUse, XmlSuite suite, ObjectBag objectBag, IConfiguration configuration) {
    if (reUse && suite.useGlobalThreadPool()) {
      // Use the global pool. A parallel <test> also runs its test methods on it, and
      // TestTaskExecutor usually creates it first, with the same factory method. When the pool is a
      // ForkJoinPool, and the data-driven method runs on a worker of it, that worker runs rows
      // while it waits. See runWithWorkStealing and GITHUB-3242.
      return (ExecutorService)
          objectBag.createIfRequired(
              ExecutorService.class,
              () ->
                  configuration
                      .getExecutorServiceFactory()
                      .createGlobalThreadPool(
                          suite.getThreadCount(), ThreadUtil.THREAD_NAME + "-test"));
    }
    // The data provider pool. The suite shares one pool when isShareThreadPoolForDataProviders is
    // set. Otherwise each data-driven method gets its own pool. The configured factory builds it,
    // so a custom -threadpoolfactoryclass applies here too, as in TestTaskExecutor and ThreadUtil.
    int dataProviderThreadCount = suite.getDataProviderThreadCount();
    Supplier<Object> supplier =
        () ->
            configuration
                .getExecutorServiceFactory()
                .create(
                    dataProviderThreadCount,
                    dataProviderThreadCount,
                    0L,
                    TimeUnit.MILLISECONDS,
                    new LinkedBlockingQueue<>(),
                    threadFactory());
    if (reUse) {
      return (ExecutorService) objectBag.createIfRequired(ExecutorService.class, supplier);
    }
    return (ExecutorService) supplier.get();
  }

  private static ThreadFactory threadFactory() {
    return new TestNGThreadFactory("PoolService");
  }
}
