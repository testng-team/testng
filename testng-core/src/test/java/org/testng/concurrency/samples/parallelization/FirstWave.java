package org.testng.concurrency.samples.parallelization;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Holds the first wave of a parallel run until all of its members have started.
 *
 * <p>The verifications of {@link BaseParallelizationTest} read the first {@code N} events of a log
 * as {@code N} start events. A fixed delay after each start cannot make this true, because the
 * thread scheduler of the machine decides when each worker starts. GITHUB-3306 shows starts spread
 * over more than 800 ms on CI runners.
 *
 * <p>A scenario declares the size of each first wave before the run. {@link TestNgRunStateListener}
 * then logs each start event through this class. The first {@code N} arrivals wait until all {@code
 * N} have arrived. No member of the wave can log a later event before the last member logs its
 * start, so the first {@code N} events are the {@code N} start events on every machine.
 *
 * <p>Suites also have a refill rule. When a suite finishes, the verification expects the pool to be
 * full again before another suite finishes, unless no suite is left to start. A delay cannot make
 * this true either, because two suites can finish within a few milliseconds. {@link #finishSuite}
 * makes a suite wait to log its finish event until the pool is full again.
 *
 * <p>If TestNG starts fewer members at the same time than declared, a wait times out and this class
 * records it. The verification then fails with an explicit message. So a wave removes the
 * dependency on the thread scheduler, but it does not hide a loss of parallelism.
 */
public final class FirstWave {

  /** The default time that a member waits for the other members of its wave. */
  public static final long DEFAULT_TIMEOUT_SECONDS = 30;

  private static volatile long timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;

  private static final Map<String, Wave> WAVES = new ConcurrentHashMap<>();

  private static volatile SuitePool suitePool;

  private FirstWave() {}

  /** Removes all the declared waves. {@link TestNgRunStateTracker#reset()} calls this method. */
  static void reset() {
    WAVES.clear();
    suitePool = null;
    timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
  }

  /**
   * Sets the time that a member waits until the next {@link TestNgRunStateTracker#reset()}. A test
   * that expects a wave to time out uses it to stay short.
   */
  public static void useTimeoutSeconds(long seconds) {
    if (seconds < 1) {
      throw new IllegalArgumentException("The timeout is at least one second: " + seconds);
    }
    timeoutSeconds = seconds;
  }

  /** Returns the time that a member waits for the other members of its wave. */
  public static long timeoutSeconds() {
    return timeoutSeconds;
  }

  /** Declares that the first {@code size} test methods of a {@code <test>} start together. */
  public static void expectTestMethods(String suiteName, String testName, int size) {
    if (size < 1) {
      throw new IllegalArgumentException("A wave has at least one member: " + size);
    }
    String key = key(suiteName, testName);
    if (WAVES.putIfAbsent(key, new Wave(size)) != null) {
      throw new IllegalStateException("The wave is already declared: " + key);
    }
  }

  /**
   * Declares that {@code suiteCount} suites run on a pool of {@code poolSize} threads. The first
   * {@code min(poolSize, suiteCount)} suites start together, and the pool is full again before the
   * next suite finishes.
   */
  public static void expectSuites(int poolSize, int suiteCount) {
    if (poolSize < 1 || suiteCount < 1) {
      throw new IllegalArgumentException(
          "A suite pool has at least one thread and one suite: " + poolSize + ", " + suiteCount);
    }
    if (suitePool != null) {
      throw new IllegalStateException("The suite pool is already declared");
    }
    suitePool = new SuitePool(poolSize, suiteCount);
  }

  /**
   * Logs the start event of a test method, then waits for its first wave when one is declared.
   *
   * @return {@code false} when no wave is declared for the {@code <test>}
   */
  static boolean startTestMethod(String suiteName, String testName, Runnable logStartEvent) {
    logStartEvent.run();
    Wave wave = WAVES.get(key(suiteName, testName));
    if (wave == null) {
      return false;
    }
    wave.arrive();
    return true;
  }

  /**
   * Logs the start event of a suite, then waits for the first wave of suites if one is declared.
   */
  static void startSuite(Runnable logStartEvent) {
    SuitePool pool = suitePool;
    if (pool == null) {
      logStartEvent.run();
      return;
    }
    pool.start(logStartEvent);
  }

  /**
   * Logs the finish event of a suite. When a suite pool is declared, waits first until the pool is
   * full again or no suite is left to start.
   */
  static void finishSuite(Runnable logFinishEvent) {
    SuitePool pool = suitePool;
    if (pool == null) {
      logFinishEvent.run();
      return;
    }
    pool.finish(logFinishEvent);
  }

  /** Returns the declared size of the first wave of a {@code <test>}, or -1 when none is. */
  public static int testMethodsSize(String suiteName, String testName) {
    Wave wave = WAVES.get(key(suiteName, testName));
    return wave == null ? -1 : wave.size;
  }

  /** Returns {@code true} when a member of the wave of a {@code <test>} stopped waiting. */
  public static boolean testMethodsTimedOut(String suiteName, String testName) {
    Wave wave = WAVES.get(key(suiteName, testName));
    return wave != null && wave.timedOut;
  }

  /** Returns the declared size of the first wave of suites, or -1 when none is. */
  public static int suitesSize() {
    SuitePool pool = suitePool;
    return pool == null ? -1 : pool.firstWave.size;
  }

  /** Returns {@code true} when a starting or a finishing suite stopped waiting. */
  public static boolean suitesTimedOut() {
    SuitePool pool = suitePool;
    return pool != null && (pool.timedOut || pool.firstWave.timedOut);
  }

  private static String key(String suiteName, String testName) {
    return suiteName + "/" + testName;
  }

  private static final class Wave {
    private final int size;
    private final AtomicInteger arrivals = new AtomicInteger();
    private final CountDownLatch latch;
    private volatile boolean timedOut;

    private Wave(int size) {
      this.size = size;
      this.latch = new CountDownLatch(size);
    }

    private void arrive() {
      if (arrivals.incrementAndGet() > size) {
        // The wave is complete. A later member starts at once.
        return;
      }
      latch.countDown();
      try {
        if (!latch.await(timeoutSeconds, TimeUnit.SECONDS)) {
          timedOut = true;
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        timedOut = true;
      }
    }
  }

  private static final class SuitePool {
    private final int poolSize;
    private final int suiteCount;
    private final Wave firstWave;
    private int started;
    private int finished;
    private volatile boolean timedOut;

    private SuitePool(int poolSize, int suiteCount) {
      this.poolSize = poolSize;
      this.suiteCount = suiteCount;
      this.firstWave = new Wave(Math.min(poolSize, suiteCount));
    }

    private void start(Runnable logStartEvent) {
      synchronized (this) {
        logStartEvent.run();
        started++;
        notifyAll();
      }
      // Outside the lock: a member of the first wave must not stop the others from starting.
      firstWave.arrive();
    }

    private synchronized void finish(Runnable logFinishEvent) {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
      // The finish event that empties a slot must come after the start event that refills the
      // previous one. Otherwise, two finish events in a row leave the pool short.
      while (started - finished < poolSize && started < suiteCount) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) {
          timedOut = true;
          break;
        }
        try {
          TimeUnit.NANOSECONDS.timedWait(this, remaining);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          timedOut = true;
          break;
        }
      }
      logFinishEvent.run();
      finished++;
    }
  }
}
