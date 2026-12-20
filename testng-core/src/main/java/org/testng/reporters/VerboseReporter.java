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
 * A listener that prints a message when each test or configuration method starts, and when it ends.
 * At the end of each {@code <test>}, it prints a summary.
 *
 * <p>TestNG adds this listener, with the prefix {@code "[TestNG] "}, when the default listeners are
 * on and {@code TestNG.setVerbose}, or the {@code -verbose} option, gives a level of 5 or more. The
 * {@code verbose} attribute of {@code <suite>} does not add it.
 *
 * <p>The RUNNING message names the suite and the {@code <test>}. A message about a method quotes
 * the {@code <test>} of its own result, and a suite configuration method quotes the suite
 * (GITHUB-3865).
 *
 * @since 6.4
 */
public class VerboseReporter implements IConfigurationListener, ITestListener {

  /** A prefix that a caller can pass to the constructor. TestNG passes {@code "[TestNG] "}. */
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
   * Creates a listener that starts each line that it prints with {@code prefix}.
   *
   * @param prefix the text at the start of each line.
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
   * Prints the names of the suite and the {@code <test>}, and its number of test methods. This
   * listener prints the values of each invocation, so it always asks for the snapshots of the
   * suite. {@link TextReporter} asks only at verbose level 2 or more.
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

  /**
   * Prints the summary of a {@code <test>}. "Tests run" is the number of test methods, not of
   * invocations. "Skips" lists the skipped methods, not their number.
   */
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
   * Prints a message for a result. It starts with the status and the text that {@link
   * #getMethodDeclaration} gives. It can then give the values, the time, the description, the
   * invocation number, the success percentage, the stack trace and the custom attributes.
   *
   * @param st the status to print.
   * @param itr the result to describe.
   * @param isConfMethod {@code true} when the result is of a configuration method.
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
        // Status has no other value.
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
      // When the number of values differs from the number of parameters, print the two counts
      // instead of the values.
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

  /**
   * Prints a message to standard output. Each line of the message starts with the prefix.
   *
   * @param message the message to print.
   */
  protected void log(String message) {
    // prefix all output lines
    System.out.println(message.replaceAll("(?m)^", prefix));
  }

  /**
   * The name a message quotes for a result. It comes from the result itself, not from the context
   * that started last: TestNG uses one instance of this listener for all the tests of a run, so a
   * shared field names the wrong {@code <test>} when tests run in parallel, and no {@code <test>}
   * at all for the configuration methods of a suite, which run before the first {@code <test>}
   * starts and after the last one finishes. Those methods belong to the suite, so they quote its
   * name.
   *
   * @param result the result to describe.
   * @return the name of the suite for a suite configuration method, the name of the {@code <test>}
   *     for every other method, and {@code "UNKNOWN"} when the result has no context.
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
   * Describes a method for a message.
   *
   * @param result the result to describe.
   * @return the name that {@link #nameOf} gives, in quotes. Then the annotation of a configuration
   *     method, the qualified name of the method and its parameter types. For example: {@code "T"
   *     - @BeforeClass test.CheckCount.setUp(java.lang.String)}.
   */
  private String getMethodDeclaration(ITestResult result) {
    ITestNGMethod method = result.getMethod();

    // Utils.detailedMethodName does similar work. This method could use it instead.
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
