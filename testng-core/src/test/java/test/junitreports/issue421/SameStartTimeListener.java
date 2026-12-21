package test.junitreports.issue421;

import java.util.ArrayList;
import org.testng.IResultMap;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.internal.TestResult;

// Quick tests often start in the same millisecond. When the test ends, before the reporters run,
// this listener gives the passed results one start time and one end time.
public class SameStartTimeListener implements ITestListener {

  private static final long START = 1_000L;

  @Override
  public void onFinish(ITestContext context) {
    IResultMap passed = context.getPassedTests();
    for (ITestResult result : new ArrayList<>(passed.getAllResults())) {
      TestResult sameStart = TestResult.newTestResultFrom((TestResult) result, context, START);
      sameStart.setEndMillis(START);
      passed.removeResult(result);
      passed.addResult(sameStart);
    }
  }
}
