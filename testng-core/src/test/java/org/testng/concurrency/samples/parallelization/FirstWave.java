package org.testng.concurrency.samples.parallelization;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.Factory;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Holds the first wave of a parallel run until all of its members have started.
 *
 * <p>The verifications of {@link BaseParallelizationTest} read the first {@code N} events of a log
 * as {@code N} start events. A fixed delay after each start cannot make this true, because the
 * thread scheduler of the machine decides when each worker starts. GITHUB-3306 shows starts spread
 * over more than 800 ms on CI runners.
 *
 * <p>A scenario declares its first waves before the run, usually with {@link
 * #expectFirstWaves(XmlSuite...)}, which derives them from the configuration. {@link
 * TestNgRunStateListener} then logs each start event through this class. The first {@code N}
 * arrivals wait until all {@code N} have arrived. No member of the wave can log a later event
 * before the last member logs its start, so the first {@code N} events are the {@code N} start
 * events on every machine.
 *
 * <p>This class only holds the first wave. It does not control the order of the later start and
 * finish events, so the verifications check those events for every order that TestNG can produce.
 *
 * <p>If TestNG starts fewer members at the same time than declared, a wait times out and this class
 * records it. The first timeout also opens the wave for good, so the later members do not wait
 * again. The verification then fails with an explicit message. So a wave removes the dependency on
 * the thread scheduler, but it does not hide a loss of parallelism.
 */
public final class FirstWave {

  /** The default time that a member waits for the other members of its wave. */
  public static final long DEFAULT_TIMEOUT_SECONDS = 30;

  private static final String SUITES = "<suites>";

  private static final Map<String, Wave> WAVES = new ConcurrentHashMap<>();

  private static final Map<Class<?>, FactoryInstances> FACTORIES = new ConcurrentHashMap<>();

  private static volatile long timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;

  private FirstWave() {}

  /** Removes all the declared waves. {@link TestNgRunStateTracker#reset()} calls this method. */
  static void reset() {
    WAVES.clear();
    FACTORIES.clear();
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

  /**
   * Declares the first wave of each {@code <test>} that runs its methods in parallel.
   *
   * <p>The size of a wave is the smaller of two numbers from the configuration: the thread count of
   * the {@code <test>}, and the number of test methods of its classes, one per instance that a
   * factory creates. Data provider rows do not count, because the rows of one method run on the
   * thread of that method.
   *
   * <p>This method does not run a factory method: a class with one must be declared first with
   * {@link #expectFactoryInstances(Class, Class, int)}. The rows of a factory constructor are read
   * from the {@code dataProviderParam} parameter of the {@code <test>}.
   */
  public static void expectFirstWaves(XmlSuite... suites) {
    for (XmlSuite suite : suites) {
      for (XmlTest test : suite.getTests()) {
        if (test.getParallel() != XmlSuite.ParallelMode.METHODS) {
          continue;
        }
        int testMethods = 0;
        for (XmlClass xmlClass : test.getXmlClasses()) {
          testMethods += testMethodInstances(xmlClass.getSupportClass(), test);
        }
        expectTestMethods(
            suite.getName(), test.getName(), Math.min(test.getThreadCount(), testMethods));
      }
    }
  }

  /**
   * Declares the first wave of each {@code <test>}, as {@link #expectFirstWaves(XmlSuite...)} does,
   * and the first wave of suites when they run on a pool of {@code suiteThreadPoolSize} threads.
   */
  public static void expectFirstWaves(int suiteThreadPoolSize, XmlSuite... suites) {
    expectFirstWaves(suites);
    if (suiteThreadPoolSize > 1) {
      expectSuites(suiteThreadPoolSize, suites.length);
    }
  }

  /**
   * Declares that the {@code @Factory} method of {@code factoryClass} creates {@code instances}
   * instances of {@code testClass}. Call it before {@link #expectFirstWaves(XmlSuite...)}, which
   * cannot count these instances without running the factory before TestNG does.
   */
  public static void expectFactoryInstances(
      Class<?> factoryClass, Class<?> testClass, int instances) {
    if (instances < 1) {
      throw new IllegalArgumentException(
          "A factory creates at least one instance: " + factoryClass + ", " + instances);
    }
    if (FACTORIES.putIfAbsent(factoryClass, new FactoryInstances(testClass, instances)) != null) {
      throw new IllegalStateException("The factory is already declared: " + factoryClass);
    }
  }

  /** Declares that the first {@code size} test methods of a {@code <test>} start together. */
  public static void expectTestMethods(String suiteName, String testName, int size) {
    declare(key(suiteName, testName), size);
  }

  /**
   * Declares that {@code suiteCount} suites run on a pool of {@code poolSize} threads, so that the
   * first {@code min(poolSize, suiteCount)} suites start together.
   */
  public static void expectSuites(int poolSize, int suiteCount) {
    if (poolSize < 1 || suiteCount < 1) {
      throw new IllegalArgumentException(
          "A suite pool has at least one thread and one suite: " + poolSize + ", " + suiteCount);
    }
    declare(SUITES, Math.min(poolSize, suiteCount));
  }

  /**
   * Logs the start event of a test method, then waits for its first wave when one is declared.
   *
   * @return {@code false} when no wave is declared for the {@code <test>}
   */
  static boolean startTestMethod(String suiteName, String testName, Runnable logStartEvent) {
    return start(key(suiteName, testName), logStartEvent);
  }

  /**
   * Logs the start event of a suite, then waits for the first wave of suites if one is declared.
   */
  static void startSuite(Runnable logStartEvent) {
    start(SUITES, logStartEvent);
  }

  /** Returns the declared size of the first wave of a {@code <test>}, or -1 when none is. */
  public static int testMethodsSize(String suiteName, String testName) {
    return size(key(suiteName, testName));
  }

  /** Returns {@code true} when a member of the wave of a {@code <test>} stopped waiting. */
  public static boolean testMethodsTimedOut(String suiteName, String testName) {
    return timedOut(key(suiteName, testName));
  }

  /** Returns the declared size of the first wave of suites, or -1 when none is. */
  public static int suitesSize() {
    return size(SUITES);
  }

  /** Returns {@code true} when a member of the wave of suites stopped waiting. */
  public static boolean suitesTimedOut() {
    return timedOut(SUITES);
  }

  private static void declare(String key, int size) {
    if (size < 1) {
      throw new IllegalArgumentException("A wave has at least one member: " + key + ", " + size);
    }
    if (WAVES.putIfAbsent(key, new Wave(size)) != null) {
      throw new IllegalStateException("The wave is already declared: " + key);
    }
  }

  private static boolean start(String key, Runnable logStartEvent) {
    logStartEvent.run();
    Wave wave = WAVES.get(key);
    if (wave == null) {
      return false;
    }
    wave.arrive();
    return true;
  }

  private static int size(String key) {
    Wave wave = WAVES.get(key);
    return wave == null ? -1 : wave.size;
  }

  private static boolean timedOut(String key) {
    Wave wave = WAVES.get(key);
    return wave != null && wave.timedOut;
  }

  private static String key(String suiteName, String testName) {
    return suiteName + "/" + testName;
  }

  // Counts the test methods that a class adds to a <test>, one per instance.
  private static int testMethodInstances(Class<?> testClass, XmlTest test) {
    if (hasFactoryMethod(testClass)) {
      FactoryInstances declared = FACTORIES.get(testClass);
      if (declared == null) {
        throw new IllegalStateException(
            "Call FirstWave.expectFactoryInstances("
                + testClass.getSimpleName()
                + ".class, <test class>.class, <instances>) before FirstWave.expectFirstWaves");
      }
      return BaseParallelizationTest.getDeclaredTestMethods(declared.testClass).size()
          * declared.instances;
    }
    int testMethods = BaseParallelizationTest.getDeclaredTestMethods(testClass).size();
    if (hasFactoryConstructor(testClass)) {
      return testMethods * factoryRows(testClass, test);
    }
    return testMethods;
  }

  private static boolean hasFactoryMethod(Class<?> testClass) {
    for (Method method : testClass.getDeclaredMethods()) {
      if (method.isAnnotationPresent(Factory.class)) {
        return true;
      }
    }
    return false;
  }

  private static boolean hasFactoryConstructor(Class<?> testClass) {
    for (Constructor<?> constructor : testClass.getDeclaredConstructors()) {
      if (constructor.isAnnotationPresent(Factory.class)) {
        return true;
      }
    }
    return false;
  }

  // The factory data providers of the samples read their rows from the "dataProviderParam"
  // parameter: "rowOne,rowTwo", or "<class name>(rowOne,rowTwo)" for each class. See addParams.
  private static int factoryRows(Class<?> testClass, XmlTest test) {
    String param = test.getAllParameters().get("dataProviderParam");
    if (param == null) {
      throw new IllegalStateException(
          "No dataProviderParam parameter for the factory of "
              + testClass.getSimpleName()
              + " in test "
              + test.getName()
              + ": call addParams before FirstWave.expectFirstWaves");
    }
    String pattern = testClass.getSimpleName() + "(";
    int start = param.indexOf(pattern);
    // Without the pattern, the data provider reads the whole parameter as its rows.
    String rows =
        start < 0 ? param : param.substring(start + pattern.length(), param.indexOf(')', start));
    return rows.split(",", -1).length;
  }

  private static final class FactoryInstances {
    private final Class<?> testClass;
    private final int instances;

    private FactoryInstances(Class<?> testClass, int instances) {
      this.testClass = testClass;
      this.instances = instances;
    }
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
      boolean complete;
      try {
        complete = latch.await(timeoutSeconds, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        complete = false;
      }
      if (!complete) {
        timedOut = true;
        // Open the wave for good: the later members do not wait for the timeout again.
        while (latch.getCount() > 0) {
          latch.countDown();
        }
      }
    }
  }
}
