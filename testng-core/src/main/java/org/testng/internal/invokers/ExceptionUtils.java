package org.testng.internal.invokers;

import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.IInvokedMethod;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;

/**
 * Finds the exception to put on the result of a method that TestNG skips because of a configuration
 * failure.
 */
final class ExceptionUtils {
  private ExceptionUtils() {
    // Prevents instances. The class has only static methods.
  }

  static @Nullable Throwable getExceptionDetails(ITestContext context, Object instance) {
    Set<ITestResult> configResults = context.getFailedConfigurations().getAllResults();
    if (configResults.isEmpty()) {
      configResults = context.getSkippedConfigurations().getAllResults();
    }
    if (configResults.isEmpty()) {
      // No configuration method of this <test> failed or was skipped. So the skip can come from a
      // before-suite method, for example of another <test>. Use the throwable of the first
      // before-suite method that did not pass.
      return getConfigFailureException(context);
    }
    for (ITestResult configResult : configResults) {
      if (sameInstance(configResult, instance)) {
        return configResult.getThrowable();
      }
    }
    // The failed configurations hold no result for this instance. Its own configuration can still
    // be skipped, for example by a SkipException in its @BeforeClass. Then that skip is the reason,
    // not the failure of another class.
    for (ITestResult configResult : context.getSkippedConfigurations().getAllResults()) {
      if (sameInstance(configResult, instance) && configResult.getThrowable() != null) {
        return configResult.getThrowable();
      }
    }
    // No result is for this instance. The skip can come from a configuration failure in another
    // class, for example of a before-groups method. Use the throwable of the result that the set
    // returns first.
    return configResults.iterator().next().getThrowable();
  }

  // Compare by identity, not by equals. Two @Factory instances can be equal and still have their
  // own configuration results. TestNG does not control the equals method of a test class.
  @SuppressWarnings("ReferenceEquality")
  private static boolean sameInstance(ITestResult configResult, Object instance) {
    return configResult.getInstance() == instance;
  }

  private static @Nullable Throwable getConfigFailureException(ITestContext context) {
    for (IInvokedMethod method : context.getSuite().getAllInvokedMethods()) {
      ITestNGMethod m = method.getTestMethod();
      if (m.isBeforeSuiteConfiguration() && !method.getTestResult().isSuccess()) {
        return method.getTestResult().getThrowable();
      }
    }
    return null;
  }
}
