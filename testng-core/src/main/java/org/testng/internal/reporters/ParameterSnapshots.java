package org.testng.internal.reporters;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.testng.ISuite;
import org.testng.ITestContext;
import org.testng.ITestResult;

/**
 * Holds the {@link ParameterSnapshot} of each invocation of a suite. TestNG takes each snapshot
 * once, and each built-in reporter that needs it reads it.
 *
 * <p>Each {@link ISuite} has one store. The suite is the smallest object that lives as long as
 * reporting needs the store. The store covers the invocations of all the {@code <test>} tags of the
 * suite, and the listeners of their runners. It also covers the {@link org.testng.IReporter}
 * reporters, which run only after each context ends. So the end of an {@link ITestContext} drops
 * nothing. {@code TestNG.run()} calls {@link #detachFrom} to release the store after the whole run
 * reports. Two runs cannot share a store, because a suite belongs to the {@code TestNG} instance
 * that built it.
 *
 * <p>The store writes nothing to {@link ITestResult}. A result with no snapshot is not an error. A
 * reporter then falls back to {@link ITestResult#getParameters()}.
 *
 * <p>The store holds results by identity. {@link ITestResult} is a public interface, so an
 * implementation can define {@code equals()} in its own way. Then two invocations of one method
 * with the same values can be equal. The store must not merge their snapshots.
 *
 * <p>The store takes snapshots only on request. Taking a snapshot runs the {@code toString()}
 * method of each value. That is wasted work when no reporter prints the values. A reader asks with
 * {@link #requestCapture()}. For a reader that reads the store after the invocations of the run
 * end, the run asks with {@link #requestCaptureHeldUntilReporting()} instead. That choice also
 * decides whether the store can drop a snapshot during the run. See {@link #discard}.
 */
public final class ParameterSnapshots {

  /**
   * The name of the suite attribute that holds the store. Like {@code
   * IObjectDispenser.GUICE_HELPER}, it keeps an internal object in a TestNG attribute, under a name
   * that belongs to TestNG.
   */
  private static final String ATTRIBUTE = "testng.reporting-parameter-snapshots";

  private final Map<ResultKey, ParameterSnapshot> snapshots = new ConcurrentHashMap<>();
  private volatile boolean captureRequested;
  private volatile boolean heldUntilReporting;

  /**
   * Gives a suite a new store. The invocations of the suite fill it, and its reporters read it.
   *
   * @param suite the suite that is about to run.
   * @return the new store. The caller can give it to the recorder without a second lookup.
   */
  public static ParameterSnapshots attachTo(ISuite suite) {
    ParameterSnapshots parameterSnapshots = new ParameterSnapshots();
    suite.setAttribute(ATTRIBUTE, parameterSnapshots);
    return parameterSnapshots;
  }

  /**
   * Releases the store of a suite. It empties the store and removes it from the suite. So a
   * reporter that kept a reference to the store during {@code generateReport} does not keep each
   * result of the run in memory.
   *
   * @param suite the suite that has finished reporting.
   */
  public static void detachFrom(ISuite suite) {
    ParameterSnapshots parameterSnapshots = of(suite);
    if (parameterSnapshots != null) {
      parameterSnapshots.snapshots.clear();
    }
    suite.removeAttribute(ATTRIBUTE);
  }

  /**
   * Returns the store of a suite.
   *
   * @param suite the suite to report, or {@code null}.
   * @return the store, or {@code null} when the suite has none. That is the case before {@link
   *     #attachTo} and after {@link #detachFrom}. A user can also replace the attribute with a
   *     value of another type, because the attributes of a suite are public. Then this method
   *     returns {@code null} too.
   */
  public static @Nullable ParameterSnapshots of(@Nullable ISuite suite) {
    if (suite == null) {
      return null;
    }
    Object attribute = suite.getAttribute(ATTRIBUTE);
    return attribute instanceof ParameterSnapshots ? (ParameterSnapshots) attribute : null;
  }

  /**
   * Says that a reporter reads these snapshots, so the store takes them. It also says that the
   * reporter accepts that {@link #discard} drops the snapshot of a configuration method that
   * passed.
   *
   * <p>This does not mean that the reporter reads only during the invocations. {@code TextReporter}
   * reads at {@code onFinish}, after the configuration methods of its context have run, except the
   * {@code @AfterSuite} methods. The callers of this method are safe for a narrower reason. None of
   * them lists {@link org.testng.ITestContext#getPassedConfigurations()}, and {@code discard} gets
   * only those results. A reporter that starts to list them must call {@link
   * #requestCaptureHeldUntilReporting()} instead, whenever it reads.
   */
  public void requestCapture() {
    captureRequested = true;
  }

  /**
   * Does the same as {@link #requestCapture()}, for a reporter that reads the store after the
   * invocations of the run end. The store then drops nothing. A snapshot that the live reporters
   * are done with is one that this reporter has not read yet.
   *
   * <p>This uses a second flag, and not one value with an order, on purpose. Each flag is only ever
   * set to {@code true}, and neither one clears the other. So a run with both kinds of reader gets
   * the same result, whichever asks first. A default run is such a run. {@code TestHTMLReporter}
   * asks for live snapshots, and {@code XMLReporter} asks for held ones. One field that holds the
   * highest request needs a read and then a write. {@code <suite parallel="tests">} makes these
   * calls from two runners at the same time, so those two steps could mix.
   */
  public void requestCaptureHeldUntilReporting() {
    captureRequested = true;
    heldUntilReporting = true;
  }

  /**
   * Calls {@link #requestCapture()} for a reporter that has a suite but not a store. When the suite
   * has no store, nobody takes its snapshots, and the reporter has nothing to do.
   *
   * <p>Call it from {@link org.testng.ITestListener#onStart(org.testng.ITestContext)}. That is
   * early enough. A context starts before its own {@code @BeforeTest} methods and before its
   * invocations. TestNG announces only the suite configuration methods earlier. TestNG injects no
   * values into them. They get only {@code @Parameters} strings, and a string gives the same text
   * at any time.
   *
   * @param suite the suite that is about to run the invocations that the caller reports.
   */
  public static void requestCaptureFor(@Nullable ISuite suite) {
    ParameterSnapshots snapshots = of(suite);
    if (snapshots != null) {
      snapshots.requestCapture();
    }
  }

  /**
   * Calls {@link #requestCaptureHeldUntilReporting()} for a reporter that reads the store after the
   * invocations of the run end. Such a reporter does not listen to the test lifecycle, so it cannot
   * ask itself. The run asks for it. See {@link ParameterSnapshotReader#requestCaptureIfAnyReads}.
   *
   * @param suite a suite that is about to run. None of its invocations has started.
   */
  public static void requestCaptureHeldUntilReportingFor(@Nullable ISuite suite) {
    ParameterSnapshots snapshots = of(suite);
    if (snapshots != null) {
      snapshots.requestCaptureHeldUntilReporting();
    }
  }

  /**
   * Captures the values that {@code result} was invoked with, unless the store already has them.
   * Call it at a point in the lifecycle that the invocation has not passed yet. It does nothing
   * when nobody asked for the snapshots.
   *
   * <p>A call for a result that the store already has does nothing. So two internal paths that
   * announce the same invocation cannot capture it twice. The check does not use {@code
   * computeIfAbsent}, on purpose. Taking the snapshot calls the {@code toString()} method of each
   * value. {@link ConcurrentHashMap} requires the mapping function to be short and to change
   * nothing else. TestNG captures a result on the thread of its own invocation. So two threads
   * never capture the same result at the same time.
   *
   * @param result the result that an invocation starts with.
   */
  public void captureIfAbsent(ITestResult result) {
    if (!captureRequested) {
      return;
    }
    ResultKey key = new ResultKey(result);
    if (snapshots.containsKey(key)) {
      return;
    }
    ParameterSnapshot snapshot;
    try {
      snapshot = snapshotOf(result);
    } catch (Throwable reading) {
      // This does not guard the text, because Utils#toString guards that. It guards the read of
      // the result, and only an ITestResult from another project can fail there. The guard is here,
      // and not where reportedParametersOf reads the same values, because this runs inside the
      // invocation. Here an exception fails a test that has no fault. There it costs only a report.
      return;
    }
    if (snapshot != null) {
      snapshots.put(key, snapshot);
    }
  }

  /**
   * Returns the snapshot of a result.
   *
   * @param result the result to report.
   * @return the snapshot, or {@code null} when the store has none.
   */
  public @Nullable ParameterSnapshot find(ITestResult result) {
    return snapshots.get(new ResultKey(result));
  }

  /**
   * Returns what a reporter prints for a result. That is the values that its invocation ran with,
   * except those that a listener replaced in the result. A listener does that to hide a value, such
   * as a password, so the reports must not show the first one.
   *
   * <p>TestNG sees that a value is another object. It cannot see that a listener changed the state
   * of the same object, because a test can do that too. Then the report shows the first state.
   *
   * <p>When the store has no snapshot, this method uses the values of the result itself. For
   * example, these results have no snapshot:
   *
   * <ul>
   *   <li>A configuration method that TestNG skips because an earlier one failed. TestNG never
   *       computes its parameters, because that can fail for a method that does not run.
   *   <li>An invocation that TestNG never found values for. Examples are a lazy factory instance
   *       that TestNG could not create, and a method with no data provider that a dependency skips.
   *   <li>A result from a suite with no store, or from a store that nobody asked to capture.
   * </ul>
   *
   * <p>For those results, this method reads {@link ITestResult#getParameters()}. So the {@code
   * toString()} method of each value runs when TestNG writes the report, not when the invocation
   * starts. That is late but safe. {@link org.testng.internal.Utils#toString} guards it, as it
   * guards a capture.
   *
   * @param snapshots the store of the suite to report, or {@code null} when it has none.
   * @param result the result to report.
   * @return the values as text, or {@code null} when there is nothing to report.
   */
  public static @Nullable ParameterSnapshot reportedParametersOf(
      @Nullable ParameterSnapshots snapshots, ITestResult result) {
    if (snapshots == null) {
      return snapshotOf(result);
    }
    ParameterSnapshot captured = snapshots.find(result);
    return captured != null ? snapshots.updated(result, captured) : snapshotOf(result);
  }

  /**
   * Returns the snapshot for what the result holds now, and stores it. So the text of a replaced
   * value is also taken only once.
   *
   * <p>The store keeps only the last snapshot. When a report reads a replacement, and a listener
   * then puts the first object back, that object counts as a new replacement. The next report shows
   * its state at that time, not its state when the invocation started.
   *
   * <p>The readers of one result must read it one after the other. The built-in reporters do: a
   * live reporter reads on the thread that calls the listeners, and the other ones read when the
   * {@code <test>} or the run ends. Two readers at the same time could each take the text of a
   * replaced value. Neither of them would show the value that the listener replaced.
   */
  private @Nullable ParameterSnapshot updated(ITestResult result, ParameterSnapshot captured) {
    ParameterSnapshot updated =
        captured.updatedFrom(result.getParameters(), result.getMethod().getParameterTypes());
    if (updated != null && updated != captured) {
      snapshots.replace(new ResultKey(result), captured, updated);
    }
    return updated;
  }

  /**
   * Does the same as {@link #reportedParametersOf(ParameterSnapshots, ITestResult)}, for a caller
   * that has a result but not a store.
   *
   * <p>The suite owns the snapshots of everything it ran, and the result leads back to the suite.
   * Most readers need this. TestNG gives an {@link org.testng.IReporter} all the suites of the run
   * at once, so it has no single suite. {@code VerboseReporter} prints while the run goes on, so it
   * has no single moment to look up a store. A reader that has a context looks up the store once
   * and calls the other method. {@code TextReporter} does this, because it reports one context at a
   * time.
   *
   * <p>A result has no context when TestNG built it outside one. For example, TestNG builds the
   * result that a configuration method gets as a parameter before it binds the invocation to a
   * context. Then there is no suite to ask. So this method reads the values of the result itself,
   * as for any other result that has no snapshot.
   *
   * @param result the result to report.
   * @return the values as text, or {@code null} when there is nothing to report.
   */
  public static @Nullable ParameterSnapshot reportedParametersOf(ITestResult result) {
    ITestContext context = result.getTestContext();
    return reportedParametersOf(context != null ? of(context.getSuite()) : null, result);
  }

  /** Returns the values of a result in the form that a report writes, or {@code null} if none. */
  private static @Nullable ParameterSnapshot snapshotOf(ITestResult result) {
    return ParameterSnapshot.of(result.getParameters(), result.getMethod().getParameterTypes());
  }

  /**
   * Returns the values of a result as plain text, for the reports that need only the text. {@code
   * EmailableReporter2}, {@code TestHTMLReporter} and the {@code jq} reports use it. They have no
   * attribute to state a {@code null} value, and they do not use the console form.
   *
   * <p>Here, no snapshot and no values give the same answer. These cases have nothing to describe:
   * a result with no values, an invocation of a method with no parameters, and an invocation that
   * got the wrong number of values from a data provider. Each caller wrote the same {@code null}
   * check for this. A reader that needs more than the text reads the {@link ParameterSnapshot}
   * instead. The console reporters report the count difference, and the XML report states a {@code
   * null} value.
   *
   * @param result the result to report.
   * @return the values as a report writes them, or an empty list when there are none.
   */
  public static List<String> reportedPlainValuesOf(ITestResult result) {
    ParameterSnapshot snapshot = reportedParametersOf(result);
    return snapshot == null ? Collections.emptyList() : snapshot.plainValues();
  }

  /**
   * Offers back the snapshot of a configuration method that passed. With the default listener
   * order, {@link ParameterSnapshotRecorder} calls this after the built-in live reporters hear that
   * the method passed.
   *
   * <p>The caller knows one half of this decision, and the store knows the other half. So the store
   * decides. The caller knows that, with the default order, the built-in live reporters have heard
   * that the method passed. Only the store knows whether a reporter that has not run yet still
   * needs the snapshot. A reporter that reads at {@code generateReport} does need it, because
   * {@code testng-results.xml} lists the configuration methods that passed. So a run that asked
   * with {@link #requestCaptureHeldUntilReporting()} keeps each snapshot until {@link #detachFrom}
   * releases it. A run whose readers are all live reporters drops the snapshot here.
   *
   * <p>Like {@link #captureIfAbsent}, it returns at once when nothing is captured. The invocations
   * of {@code @BeforeMethod} and {@code @AfterMethod} methods are the most frequent events of a
   * run, and then there is nothing to drop.
   *
   * @param result the result that the live reporters are done with.
   */
  public void discard(ITestResult result) {
    if (!discardsWhatIsDone()) {
      return;
    }
    snapshots.remove(new ResultKey(result));
  }

  /**
   * Returns whether {@code discard} drops snapshots. The name shows that {@code discard} sometimes
   * keeps a snapshot on purpose.
   */
  private boolean discardsWhatIsDone() {
    return captureRequested && !heldUntilReporting;
  }

  /**
   * Returns whether the store holds no snapshot. {@link #detachFrom} leaves the store empty.
   *
   * @return {@code true} when the store is empty.
   */
  public boolean isEmpty() {
    return snapshots.isEmpty();
  }

  private static final class ResultKey {

    private final ITestResult result;

    ResultKey(ITestResult result) {
      this.result = result;
    }

    // Compare by identity, on purpose. That is why this wrapper exists. The key is one exact
    // result, not a result that is equal to it. For the same reason, hashCode uses the identity
    // hash.
    @SuppressWarnings("ReferenceEquality")
    @Override
    public boolean equals(@Nullable Object other) {
      return other instanceof ResultKey && ((ResultKey) other).result == result;
    }

    @Override
    public int hashCode() {
      return System.identityHashCode(result);
    }
  }
}
