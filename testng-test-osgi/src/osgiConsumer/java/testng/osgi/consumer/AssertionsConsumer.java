package testng.osgi.consumer;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;

/**
 * What an OSGi test bundle written for TestNG 7.12.0 does: it hands a test class of its own to
 * TestNG and reads the outcome back through a listener.
 *
 * <p>Compiled against the {@code apiBaselineVersion} jar and packaged once per manifest style a
 * consumer of 7.12.0 may have. Both manifests must keep working (#3643). The class is loaded
 * through its own bundle, so only that manifest decides what it and TestNG's run of {@link
 * SampleTest} can see.
 */
public class AssertionsConsumer implements Runnable {

  @Override
  public void run() {
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setVerbose(0);
    testng.setTestClasses(new Class<?>[] {SampleTest.class});
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();

    expect("passed", results.getPassedTests(), "assertPasses", "softAssertPasses");
    expect("failed", results.getFailedTests(), "assertFails");
    expect("skipped", results.getSkippedTests(), "skippedAfterFailure");
    ITestResult failure = results.getFailedTests().get(0);
    if (failure.getStatus() != ITestResult.FAILURE
        || !(failure.getThrowable() instanceof AssertionError)
        || !failure.getThrowable().getMessage().contains("fails on purpose")) {
      throw new IllegalStateException(
          "assertFails did not fail with its assertion", failure.getThrowable());
    }
    if (testng.getStatus() == 0) {
      throw new IllegalStateException("TestNG reported success despite a failed test");
    }
  }

  private static void expect(String outcome, List<ITestResult> actual, String... expected) {
    Set<String> names = new TreeSet<>();
    for (ITestResult result : actual) {
      names.add(result.getMethod().getMethodName());
    }
    if (!names.equals(new TreeSet<>(List.of(expected)))) {
      throw new IllegalStateException(
          outcome + " tests: expected " + List.of(expected) + " but were " + names);
    }
  }
}
