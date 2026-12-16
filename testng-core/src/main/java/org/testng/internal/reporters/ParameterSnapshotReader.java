package org.testng.internal.reporters;

import java.util.Collection;
import org.testng.IReporter;
import org.testng.ISuite;

/**
 * Marks a built-in reporter that reads the parameter snapshots but does not listen to the test
 * lifecycle. Such a reporter cannot ask for the snapshots itself, so the run asks for it.
 *
 * <p>How a reporter asks depends on how TestNG calls it, not on what it reads:
 *
 * <ul>
 *   <li>An {@link IReporter} that is registered on the {@code TestNG} instance runs only after all
 *       the suites end. It asks by implementing this interface. {@code addReporter} and {@code
 *       addListener} register a reporter in this way. {@code initializeDefaultListeners} registers
 *       most built-in reports in this way.
 *   <li>A reporter that listens to the test lifecycle, such as {@code TextReporter} or {@code
 *       VerboseReporter}, learns when a context starts. It asks for itself there, with {@link
 *       ParameterSnapshots#requestCaptureFor}. Only the reporter can decide this. For example,
 *       {@code TextReporter} reads the snapshots only when its verbose level is high enough.
 * </ul>
 *
 * <p>This interface extends {@link IReporter}, so each class that implements it is a reporter. That
 * matters because {@link #requestCaptureIfAnyReads} looks only at the reporters of the run. If a
 * class that is not a reporter could implement this interface, the scan would not see it. {@code
 * XMLSuiteResultWriter}, and the {@code Model} class and the panels of {@code jq}, need care. They
 * read the snapshots, but they are not reporters.
 *
 * <p>A reporter that the scan does not see gets a stored snapshot only when some reporter asked for
 * one. Otherwise it falls back to {@link org.testng.ITestResult#getParameters()}, and nothing
 * reports that. It also loses data. The request tells the store to keep the snapshots that the live
 * reporters are done with. Without the request, the store can drop the snapshot of each
 * configuration method that passed. It does so when a live reporter asked for the snapshots with
 * {@link ParameterSnapshots#requestCapture()}. A reporter that reads at the end needs exactly
 * those. {@code XMLReporter} and {@code Main} both need them. A default run registers both, so only
 * a test that runs one of them alone shows whether that one asks.
 *
 * <p>This interface is internal, and it has no methods to implement. A class that implements it
 * says something about the reporting of TestNG itself. It is not a place for other code to plug in.
 * A reporter from another project that wants the snapshots implements {@link
 * org.testng.ITestListener} and asks, as {@code TextReporter} does.
 */
public interface ParameterSnapshotReader extends IReporter {

  /**
   * Asks each suite to take the snapshots and keep them for reporting, when one of the reporters
   * implements this interface.
   *
   * <p>Call it once, where TestNG knows each reporter of the run and no suite has started. Then the
   * request comes before the first invocation of the run. So a store never holds the snapshots of
   * only some of the invocations of a suite. A request for each invocation could not promise that.
   * This also keeps the cost low. A run whose reporters read no snapshot takes no snapshot. Taking
   * a snapshot calls the {@code toString()} method of each value once for each invocation.
   *
   * @param reporters the reporters of the run.
   * @param suites the suites that are about to run. None of them has started.
   */
  static void requestCaptureIfAnyReads(
      Collection<? extends IReporter> reporters, Collection<ISuite> suites) {
    if (reporters.stream().anyMatch(ParameterSnapshotReader.class::isInstance)) {
      suites.forEach(ParameterSnapshots::requestCaptureHeldUntilReportingFor);
    }
  }
}
