package testng.osgi.consumer;

import java.util.List;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;

/**
 * Runs {@link NoAssertionsSampleTest} through TestNG, for a runtime that provisions TestNG and
 * JCommander only.
 */
public class NoAssertionsConsumer implements Runnable {

  @Override
  public void run() {
    TestNG testng = new TestNG(false);
    testng.setUseDefaultListeners(false);
    testng.setVerbose(0);
    testng.setTestClasses(new Class<?>[] {NoAssertionsSampleTest.class});
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(results);
    testng.run();

    expectOne("passed", results.getPassedTests(), "passes");
    expectOne("failed", results.getFailedTests(), "fails");
    Throwable failure = results.getFailedTests().get(0).getThrowable();
    if (!(failure instanceof IllegalStateException)) {
      throw new IllegalStateException("fails did not fail with its own exception", failure);
    }
  }

  private static void expectOne(String outcome, List<ITestResult> actual, String expected) {
    if (actual.size() != 1 || !actual.get(0).getMethod().getMethodName().equals(expected)) {
      throw new IllegalStateException("expected only " + expected + " " + outcome + ": " + actual);
    }
  }
}
