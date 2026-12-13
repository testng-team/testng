package org.testng.invocationcount.samples;

import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.testng.IDataProviderInterceptor;
import org.testng.IDataProviderMethod;
import org.testng.IRetryAnalyzer;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;

/**
 * Methods whose invocations a setup failure, a failure, the time-out or a retry ends before the
 * last one, with the {@code firstTimeOnly} and {@code lastTimeOnly} configuration methods around
 * them.
 */
public class StoppedTimedInvocationsSample {

  /** The names of the methods that ran, in the order they started. */
  public static final List<String> CALLS = new CopyOnWriteArrayList<>();

  /** Lets the second invocation of {@link TimedOut#f()} end. */
  public static volatile CountDownLatch release = new CountDownLatch(1);

  /** The thread that runs the second invocation of {@link TimedOut#f()}. */
  public static volatile @Nullable Thread worker;

  public static void reset() {
    CALLS.clear();
    ParallelRetries.reset();
    RetryEachRowOnce.reset();
    release = new CountDownLatch(1);
    worker = null;
  }

  private static long invocationsOfF() {
    return CALLS.stream().filter("f"::equals).count();
  }

  public static class FailsOnTheSecondInvocation {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 10_000)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        throw new IllegalStateException("second invocation");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The second invocation of {@link #f()} ignores the interrupt at the time-out, and ends only when
   * the test counts down {@link #release}. The first invocation returns at once, so the second one
   * starts well before the time-out, also on a busy machine.
   */
  public static class TimedOut {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 2_000)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        worker = Thread.currentThread();
        awaitIgnoringInterrupts(release);
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** The setup fails, so no invocation of {@link #f()} runs. */
  public static class SetUpFails {
    @BeforeMethod
    public void beforeMethod() {
      CALLS.add("beforeMethod");
      throw new IllegalStateException("setup");
    }

    @Test(invocationCount = 3, invocationTimeOut = 10_000)
    public void f() {
      CALLS.add("f");
    }

    @AfterMethod(lastTimeOnly = true, alwaysRun = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The second invocation of {@link #f()} fails, which ends the timed call. The retry runs the
   * three invocations again, and they pass.
   */
  public static class RetriedTimedCall {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 10_000, retryAnalyzer = RetryOnce.class)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        throw new IllegalStateException("second invocation");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** The last invocation of {@link #f()} fails, and its retry passes. No time-out. */
  public static class RetriedLastInvocation {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 2, retryAnalyzer = RetryOnce.class)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        throw new IllegalStateException("second invocation");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The timed call of {@link #f(int)} fails. The retry asks the data provider for the row again,
   * and the data provider fails, so the retry invokes nothing.
   */
  public static class RetryWithoutARow {
    private int rows;

    @DataProvider(cacheDataForTestRetries = false)
    public Object[][] once() {
      if (rows++ > 0) {
        throw new IllegalStateException("no row for the retry");
      }
      return new Object[][] {{1}};
    }

    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(
        invocationCount = 2,
        invocationTimeOut = 10_000,
        dataProvider = "once",
        retryAnalyzer = RetryOnce.class)
    public void f(int row) {
      CALLS.add("f");
      throw new IllegalStateException("first invocation");
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The call of {@link #f(int)} for the first row fails. The retry asks the data provider again,
   * and reading the rows it gets fails, in {@code hasNext()} or in {@code next()}, so the retry
   * invokes nothing. The rows of the first call that are left still have to run.
   */
  public abstract static class RetryWhoseRowsFail {
    private final List<Object[]> rows;
    private final boolean inHasNext;
    private int calls;

    RetryWhoseRowsFail(boolean inHasNext, Object[]... rows) {
      this.inHasNext = inHasNext;
      this.rows = List.of(rows);
    }

    @DataProvider(cacheDataForTestRetries = false)
    public Iterator<Object[]> rows() {
      if (calls++ == 0) {
        return rows.iterator();
      }
      return new Iterator<Object[]>() {
        @Override
        public boolean hasNext() {
          if (inHasNext) {
            throw new IllegalStateException("hasNext of the retry");
          }
          return true;
        }

        @Override
        public Object[] next() {
          throw new IllegalStateException("next of the retry");
        }
      };
    }

    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(dataProvider = "rows", retryAnalyzer = RetryOnce.class)
    public void f(int row) {
      CALLS.add("f" + row);
      if (row == 1) {
        throw new IllegalStateException("first row");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** The retry of the only row fails in {@code hasNext()}. */
  public static class LastRetryFailsInHasNext extends RetryWhoseRowsFail {
    public LastRetryFailsInHasNext() {
      super(true, new Object[] {1});
    }
  }

  /** The retry of the only row fails in {@code next()}. */
  public static class LastRetryFailsInNext extends RetryWhoseRowsFail {
    public LastRetryFailsInNext() {
      super(false, new Object[] {1});
    }
  }

  /** The retry of the first row fails in {@code hasNext()}, and the second row is left. */
  public static class RetryFailsInHasNextWithARowLeft extends RetryWhoseRowsFail {
    public RetryFailsInHasNextWithARowLeft() {
      super(true, new Object[] {1}, new Object[] {2});
    }
  }

  /** The retry of the first row fails in {@code next()}, and the second row is left. */
  public static class RetryFailsInNextWithARowLeft extends RetryWhoseRowsFail {
    public RetryFailsInNextWithARowLeft() {
      super(false, new Object[] {1}, new Object[] {2});
    }
  }

  /**
   * Both rows of a parallel data provider fail once, and their retries ask the data provider again
   * at the same time. {@link ParallelRetriesInterceptor} and {@link RetryEachRowOnce} order them:
   * the retry of row 2 starts while the retry of row 1 has its rows from the data provider, and
   * gets its own rows after the retry of row 1 has read its row.
   */
  @Listeners(ParallelRetriesInterceptor.class)
  public static class ParallelRetries {
    /** The row whose retry asks the data provider on this thread. */
    static final ThreadLocal<@Nullable Integer> RETRYING_ROW = new ThreadLocal<>();

    static volatile CountDownLatch firstHasItsRows = new CountDownLatch(1);
    static volatile CountDownLatch secondAsks = new CountDownLatch(1);
    static volatile CountDownLatch firstReadItsRow = new CountDownLatch(1);

    static final Set<Integer> FAILED_ROWS = ConcurrentHashMap.newKeySet();

    static void reset() {
      firstHasItsRows = new CountDownLatch(1);
      secondAsks = new CountDownLatch(1);
      firstReadItsRow = new CountDownLatch(1);
      FAILED_ROWS.clear();
    }

    @DataProvider(parallel = true, cacheDataForTestRetries = false)
    public Object[][] rows() {
      if (Integer.valueOf(2).equals(RETRYING_ROW.get())) {
        secondAsks.countDown();
      }
      return new Object[][] {{1}, {2}};
    }

    @Test(dataProvider = "rows", retryAnalyzer = RetryEachRowOnce.class)
    public void f(int row) {
      CALLS.add("f" + row);
      if (FAILED_ROWS.add(row)) {
        throw new IllegalStateException("first attempt of row " + row);
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** Orders the data provider calls of the retries of {@link ParallelRetries}. */
  public static class ParallelRetriesInterceptor implements IDataProviderInterceptor {
    @Override
    public Iterator<Object[]> intercept(
        Iterator<Object[]> original,
        IDataProviderMethod dataProviderMethod,
        ITestNGMethod method,
        ITestContext iTestContext) {
      @Nullable Integer row = ParallelRetries.RETRYING_ROW.get();
      ParallelRetries.RETRYING_ROW.remove();
      if (Integer.valueOf(1).equals(row)) {
        ParallelRetries.firstHasItsRows.countDown();
        awaitOrRecord(ParallelRetries.secondAsks, "the retry of row 2 asks");
        return new Iterator<Object[]>() {
          @Override
          public boolean hasNext() {
            return original.hasNext();
          }

          @Override
          public Object[] next() {
            Object[] next = original.next();
            ParallelRetries.firstReadItsRow.countDown();
            return next;
          }
        };
      }
      if (Integer.valueOf(2).equals(row)) {
        awaitOrRecord(ParallelRetries.firstReadItsRow, "the retry of row 1 reads its row");
      }
      return original;
    }
  }

  /** Retries each row of {@link ParallelRetries} once. */
  public static class RetryEachRowOnce implements IRetryAnalyzer {
    private static final Set<Integer> RETRIED_ROWS = ConcurrentHashMap.newKeySet();

    static void reset() {
      RETRIED_ROWS.clear();
    }

    @Override
    public boolean retry(ITestResult result) {
      int row = (Integer) result.getParameters()[0];
      if (!RETRIED_ROWS.add(row)) {
        return false;
      }
      if (row == 2) {
        awaitOrRecord(ParallelRetries.firstHasItsRows, "the retry of row 1 has its rows");
      }
      ParallelRetries.RETRYING_ROW.set(row);
      return true;
    }
  }

  private static void awaitOrRecord(CountDownLatch latch, String what) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) {
        CALLS.add("timed out waiting until " + what);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      CALLS.add("interrupted waiting until " + what);
    }
  }

  /**
   * The timed call of {@link #f(int)} for the first row fails. The retry asks the data provider
   * again, and the row it gets has no value for the parameter, so the retry invokes nothing. The
   * second row still has to run.
   */
  public static class RetryWithARowThatDoesNotFit {
    private int calls;

    @DataProvider(cacheDataForTestRetries = false)
    public Object[][] rows() {
      if (calls++ > 0) {
        return new Object[][] {{}};
      }
      return new Object[][] {{1}, {2}};
    }

    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(
        invocationCount = 2,
        invocationTimeOut = 10_000,
        dataProvider = "rows",
        retryAnalyzer = RetryOnce.class)
    public void f(int row) {
      CALLS.add("f" + row);
      if (row == 1) {
        throw new IllegalStateException("first row");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The invocations of {@link #f(int)} run in a thread pool and fail. The retry asks the data
   * provider again and gets a row that has no value for the parameter, so it invokes nothing.
   */
  public static class PooledRetryWithARowThatDoesNotFit {
    /** Set by {@link RetryOnceWithoutARow} for the data provider call of the retry it allows. */
    static final ThreadLocal<Boolean> RETRYING = ThreadLocal.withInitial(() -> false);

    @DataProvider(cacheDataForTestRetries = false)
    public Object[][] rows() {
      if (RETRYING.get()) {
        RETRYING.set(false);
        CALLS.add("rows for the retry");
        return new Object[][] {{}};
      }
      return new Object[][] {{1}};
    }

    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(
        invocationCount = 3,
        threadPoolSize = 3,
        dataProvider = "rows",
        retryAnalyzer = RetryOnceWithoutARow.class)
    public void f(int row) {
      CALLS.add("f");
      throw new IllegalStateException("each invocation");
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * Retries a failed method of {@link PooledRetryWithARowThatDoesNotFit} once, and makes the data
   * provider answer a row without a value for that retry.
   */
  public static class RetryOnceWithoutARow implements IRetryAnalyzer {
    private final AtomicInteger retries = new AtomicInteger();

    @Override
    public boolean retry(ITestResult result) {
      if (retries.getAndIncrement() < 1) {
        PooledRetryWithARowThatDoesNotFit.RETRYING.set(true);
        return true;
      }
      return false;
    }
  }

  /** Retries a failed method once. */
  public static class RetryOnce implements IRetryAnalyzer {
    private int retries;

    @Override
    public boolean retry(ITestResult result) {
      return retries++ < 1;
    }
  }

  private static void awaitIgnoringInterrupts(CountDownLatch latch) {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    boolean interrupted = false;
    while (true) {
      try {
        latch.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        break;
      } catch (InterruptedException e) {
        interrupted = true;
      }
    }
    if (interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
