package test.junitreports.issue421;

import java.util.ArrayList;
import java.util.List;
import org.testng.IResultMap;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.internal.TestResult;

// Quick tests often start in the same millisecond. When the test ends, before the reporters run,
// this listener gives the results of the test methods and of the failed configuration methods one
// start time and one end time. The results keep their status and their exception.
public class SameStartTimeListener implements ITestListener {

  private static final long START = 1_000L;

  @Override
  public void onFinish(ITestContext context) {
    for (IResultMap results :
        List.of(
            context.getPassedTests(),
            context.getFailedTests(),
            context.getSkippedTests(),
            context.getFailedConfigurations())) {
      for (ITestResult result : new ArrayList<>(results.getAllResults())) {
        TestResult sameStart = TestResult.newTestResultFrom((TestResult) result, context, START);
        sameStart.setEndMillis(START);
        sameStart.setStatus(result.getStatus());
        sameStart.setThrowable(result.getThrowable());
        results.removeResult(result);
        results.addResult(sameStart);
      }
    }
  }
}
