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

  @Test(description = "GITHUB-4055", timeOut = 30_000)
  public void aCycleInTheCausesDoesNotBlockTheRun() {
    TestNG testng = create(CyclicCauseSample.class);
    List<String> calls = new ArrayList<>();
    testng.addListener(
        new ITestListener() {
          @Override
          public void onTestFailure(ITestResult result) {
            calls.add("failure of " + result.getName());
          }

          @Override
          public void onTestFailedWithTimeout(ITestResult result) {
            calls.add("time-out of " + result.getName());
          }
        });

    testng.run();

    assertThat(calls).containsExactly("failure of failure", "time-out of timeOut");
  }
}
