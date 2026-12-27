package org.testng.timeout.issue4055;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import test.SimpleBaseTest;

public class CyclicCauseTest extends SimpleBaseTest {

  @Test(description = "GITHUB-4055")
  public void aCycleInTheCausesDoesNotBlockTheRun() {
    TestNG testng = create(CyclicCauseSample.class);
    List<String> calls = new ArrayList<>();
    testng.addListener(
        new ITestListener() {
          @Override
          public void onTestFailure(ITestResult result) {
            calls.add(result.getName() + " failed with " + typeOfThrowable(result));
          }

          @Override
          public void onTestFailedWithTimeout(ITestResult result) {
            calls.add(result.getName() + " timed out with " + typeOfThrowable(result));
          }
        });

    testng.run();

    // The type matters. When the search in the causes does not end, the sample throws an error, and
    // TestNG reports this error as the failure of the test.
    assertThat(calls)
        .containsExactly(
            "failure failed with EqualException", "timeOut timed out with EqualException");
  }

  private static String typeOfThrowable(ITestResult result) {
    return result.getThrowable().getClass().getSimpleName();
  }
}
