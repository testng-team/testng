package org.testng.reporters;

import java.util.Arrays;
import java.util.Collection;
import java.util.stream.Collectors;
import org.testng.IConfigurationListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.CustomAttribute;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ParameterSnapshot;
import org.testng.internal.reporters.ParameterSnapshots;

/**
 * Reporter printing out detailed messages about what TestNG is going to run and what is the status
 * of what has been just run.
 *
 * <p>To see messages from this reporter, either run Ant in verbose mode ('ant -v') or set verbose
 * level to 5 or higher
 *
 * @since 6.4
 */
public class VerboseReporter implements IConfigurationListener, ITestListener {

  /** Default prefix for messages printed out by this reporter */
  public static final String LISTENER_PREFIX = "[VerboseTestNG] ";

  private final String prefix;

  private enum Status {
    SUCCESS,
    FAILURE,
    SKIP,
    SUCCESS_PERCENTAGE_FAILURE,
    STARTED
  }

  /**
   * Create VerboseReporter with custom prefix
   *
   * @param prefix prefix for messages printed out by this reporter
   */
  public VerboseReporter(String prefix) {
    this.prefix = prefix;
  }

  @Override
  public void beforeConfiguration(ITestResult tr) {
    logTestResult(Status.STARTED, tr, true);
  }

  @Override
  public void onConfigurationFailure(ITestResult tr) {
    logTestResult(Status.FAILURE, tr, true);
  }

  @Override
  public void onConfigurationSkip(ITestResult tr) {
    logTestResult(Status.SKIP, tr, true);
  }

  @Override
  public void onConfigurationSuccess(ITestResult tr) {
    logTestResult(Status.SUCCESS, tr, true);
  }

  @Override
  public void onTestStart(ITestResult tr) {
    logTestResult(Status.STARTED, tr, false);
  }

  @Override
  public void onTestFailure(ITestResult tr) {
    logTestResult(Status.FAILURE, tr, false);
  }

  @Override
  public void onTestFailedButWithinSuccessPercentage(ITestResult tr) {
    logTestResult(Status.SUCCESS_PERCENTAGE_FAILURE, tr, false);
  }

  @Override
  public void onTestSkipped(ITestResult tr) {
    logTestResult(Status.SKIP, tr, false);
  }

  @Override
  public void onTestSuccess(ITestResult tr) {
    logTestResult(Status.SUCCESS, tr, false);
  }

  /**
   * This reporter prints every invocation it is told about, so it always reads the suite's
   * snapshots and asks for them unconditionally -- where {@link TextReporter} only does so above
   * verbose 2.
   */
  @Override
  public void onStart(ITestContext ctx) {
    ParameterSnapshots.requestCaptureFor(ctx.getSuite());
    log(
        "RUNNING: Suite: \""
            + ctx.getSuite().getName()
            + "\" Test: \""
            + ctx.getName()
            + "\" containing \""
            + ctx.getAllTestMethods().length
            + "\" Tests (config: "
            + ctx.getSuite().getXmlSuite().getFileName()
            + ")");
  }

  @Override
  public void onFinish(ITestContext context) {
    logResults(context);
  }

  private ITestNGMethod[] resultsToMethods(Collection<ITestResult> results) {
    return results.stream().map(ITestResult::getMethod).toArray(ITestNGMethod[]::new);
  }

  /** Print out test summary */
  private void logResults(ITestContext context) {
    //
    // Log test summary
    //
    ITestNGMethod[] ft = resultsToMethods(context.getFailedTests().getAllResults());
    StringBuilder sb = new StringBuilder("\n===============================================\n");
    sb.append("    ").append(context.getName()).append("\n");
    sb.append("    Tests run: ").append(context.getAllTestMethods().length);
    sb.append(", Failures: ").append(ft.length);
    sb.append(", Skips: ")
        .append(Arrays.toString(resultsToMethods(context.getSkippedTests().getAllResults())));
    int confFailures = context.getFailedConfigurations().size();
    int confSkips = context.getSkippedConfigurations().size();
    if (confFailures > 0 || confSkips > 0) {
      sb.append("\n").append("    Configuration Failures: ").append(confFailures);
      sb.append(", Skips: ").append(confSkips);
    }
    sb.append("\n===============================================");
    log(sb.toString());
  }

  /**
   * Log meaningful message for passed in arguments. Message itself is of form: $status: "$name"
   * - $methodDeclaration ($actualArguments) finished in $x ms ($run of $totalRuns), where the name
   * is the suite for a suite configuration method and the {@code <test>} for every other method.
   *
   * @param st status of passed in itr
   * @param itr test result to be described
   * @param isConfMethod is itr describing configuration method
   */
  private void logTestResult(Status st, ITestResult itr, boolean isConfMethod) {
    StringBuilder sb = new StringBuilder();
    String stackTrace = "";
    switch (st) {
      case STARTED:
        sb.append("INVOKING");
        break;
      case SKIP:
        sb.append("SKIPPED");
        stackTrace =
            itr.getThrowable() != null ? Utils.shortStackTrace(itr.getThrowable(), false) : "";
        break;
      case FAILURE:
        sb.append("FAILED");
        stackTrace =
            itr.getThrowable() != null ? Utils.shortStackTrace(itr.getThrowable(), false) : "";
        break;
      case SUCCESS:
        sb.append("PASSED");
        break;
      case SUCCESS_PERCENTAGE_FAILURE:
        sb.append("PASSED with failures");
        break;
      default:
        // not happen
        throw new RuntimeException("Unsupported test status:" + itr.getStatus());
    }
    if (isConfMethod) {
      sb.append(" CONFIGURATION: ");
    } else {
      sb.append(": ");
    }
    ITestNGMethod tm = itr.getMethod();
    int identLevel = sb.length();
    sb.append(getMethodDeclaration(itr));
    ParameterSnapshot params = ParameterSnapshots.reportedParametersOf(itr);
    if (null != params) {
      // The error might be a data provider parameter mismatch, so make
      // a special case here
      if (params.hasCountMismatch()) {
        sb.append("Wrong number of arguments were passed by the Data Provider: found ");
        sb.append(params.suppliedCount());
        sb.append(" but expected ");
        sb.append(params.expectedCount());
      } else {
        sb.append("(value(s): ");
        sb.append(String.join(", ", params.renderedValues()));
        sb.append(")");
      }
    }
    if (Status.STARTED != st) {
      sb.append(" finished in ");
      sb.append(itr.getEndMillis() - itr.getStartMillis());
      sb.append(" ms");
      if (!Utils.isStringEmpty(tm.getDescription())) {
        sb.append("\n");
        sb.append(" ".repeat(Math.max(0, identLevel)));
        sb.append(tm.getDescription());
      }
      if (tm.getInvocationCount() > 1) {
        sb.append(" (");
        sb.append(tm.getCurrentInvocationCount());
        sb.append(" of ");
        sb.append(tm.getInvocationCount());
        sb.append(")");
      }
      if (!Utils.isStringEmpty(stackTrace)) {
        sb.append("\n")
            .append(
                stackTrace, 0, stackTrace.lastIndexOf(RuntimeBehavior.getDefaultLineSeparator()));
      }
    } else {
      if (!isConfMethod && tm.getInvocationCount() > 1) {
        sb.append(" success: ");
        sb.append(tm.getSuccessPercentage());
        sb.append("%");
      }
    }
    CustomAttribute[] attributes = tm.getAttributes();
    if ((st != Status.STARTED) && (attributes != null && attributes.length != 0)) {
      String text =
          "Test Attributes: "
              + Arrays.stream(attributes)
                  .map(
                      attribute ->
                          "<" + attribute.name() + ", " + Arrays.toString(attribute.values()) + ">")
                  .collect(Collectors.joining(","));
      sb.append("\n").append(text);
    }
    log(sb.toString());
  }

  protected void log(String message) {
    // prefix all output lines
    System.out.println(message.replaceAll("(?m)^", prefix));
  }

  /**
   * The name a message quotes for a result. It comes from the result itself, not from the context
   * that started last: one reporter serves the whole run, so a shared field names the wrong {@code
   * <test>} when tests run in parallel, and no {@code <test>} at all for the configuration methods
   * of a suite, which run before the first {@code <test>} starts and after the last one finishes.
   * Those methods belong to the suite, so they quote its name.
   *
   * @param result result to be described
   * @return The name of the suite for a suite configuration method, the name of the {@code <test>}
   *     for every other method, and {@code UNKNOWN} when the result has no context.
   */
  private String nameOf(ITestResult result) {
    ITestContext context = result.getTestContext();
    if (context == null) {
      return "UNKNOWN";
    }
    ITestNGMethod method = result.getMethod();
    if (method.isBeforeSuiteConfiguration() || method.isAfterSuiteConfiguration()) {
      return context.getSuite().getName();
    }
    return context.getName();
  }

  /**
   * @param result result to be described
   * @return FQN of a class + method declaration for a method passed in ie.
   *     test.triangle.CheckCount.testCheckCount(java.lang.String)
   */
  private String getMethodDeclaration(ITestResult result) {
    ITestNGMethod method = result.getMethod();

    // see Utils.detailedMethodName
    // perhaps should rather adopt the original method instead
    StringBuilder buf = new StringBuilder();
    buf.append("\"");
    buf.append(nameOf(result));
    buf.append("\"");
    buf.append(" - ");
    String tempName = Utils.annotationFormFor(method);
    if (!tempName.isEmpty()) {
      buf.append(Utils.annotationFormFor(method)).append(" ");
    }
    buf.append(method.getQualifiedName());
    Class<?>[] objects = method.getParameterTypes();
    buf.append("(").append(Utils.stringifyTypes(objects)).append(")");
    return buf.toString();
  }

  @Override
  public String toString() {
    return "VerboseReporter{" + "prefix=" + prefix + '}';
  }
}
