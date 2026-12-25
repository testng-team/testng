package org.testng.internal.reporters;

import org.testng.IConfigurationListener;
import org.testng.ITestListener;
import org.testng.ITestResult;

/**
 * Fills the {@link ParameterSnapshots} of a suite. This is the only place where TestNG stores a
 * parameter snapshot. So the {@code toString()} method of a value runs once for each invocation,
 * however many reporters read the stored snapshot.
 *
 * <p>It listens at two points. Both come after TestNG sets the values and before the method body
 * runs. So it captures the values that the invocation starts with, whatever the method then does to
 * them:
 *
 * <ul>
 *   <li>{@code onTestStart}: {@code TestInvoker} builds the result with its parameters, sets the
 *       status to {@code STARTED}, and only then calls the listeners. It does this also for an
 *       invocation that it records as skipped and never runs.
 *   <li>{@code beforeConfiguration}: {@code ConfigInvoker} calls {@code setParameters} just before
 *       it calls the configuration listeners. A configuration method that TestNG skips because an
 *       earlier one failed is different. TestNG never computes its parameters, so there is nothing
 *       to capture and nothing to report.
 * </ul>
 *
 * <p>{@code SuiteRunner} adds it as a listener to each {@code TestRunner} of the suite, so no
 * invoker needs to know about the snapshots. It goes before the listeners that the runner already
 * has. A reporter that learns that an invocation starts must find the snapshot already taken.
 * {@link #listenerOrder()} keeps it there when the runner sorts its listeners.
 */
public final class ParameterSnapshotRecorder implements ITestListener, IConfigurationListener {

  private final ParameterSnapshots snapshots;

  /**
   * Creates a recorder that fills a store.
   *
   * @param snapshots the store of the suite.
   */
  public ParameterSnapshotRecorder(ParameterSnapshots snapshots) {
    this.snapshots = snapshots;
  }

  @Override
  public int listenerOrder() {
    return Integer.MIN_VALUE;
  }

  @Override
  public void onTestStart(ITestResult result) {
    snapshots.captureIfAbsent(result);
  }

  @Override
  public void beforeConfiguration(ITestResult result) {
    snapshots.captureIfAbsent(result);
  }

  @Override
  public void onConfigurationSuccess(ITestResult result) {
    // Offer the snapshot back, and do not drop it here. TestNG tells the configuration listeners
    // about the end of a method in reverse order. This listener is first in the list, so it hears
    // after the built-in reporters. The store decides whether to drop the
    // snapshot. See ParameterSnapshots#discard.
    snapshots.discard(result);
  }
}
