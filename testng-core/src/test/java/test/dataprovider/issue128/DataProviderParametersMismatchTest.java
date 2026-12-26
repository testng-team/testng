package test.dataprovider.issue128;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.internal.parameters.MethodMatcherException;
import test.SimpleBaseTest;

public class DataProviderParametersMismatchTest extends SimpleBaseTest {

  @Test
  public void testIfWarningsAreServed() {
    PrintStream currentErr = System.err;
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      PrintStream stream = new PrintStream(out);
      System.setErr(stream);
      TestNG tng = create(GitHub128Sample.class);
      tng.run();
      String msg = out.toString(StandardCharsets.UTF_8);
      boolean contains =
          msg.contains(
              "Missing one or more parameters that are being injected by the data provider. Please add the below arguments to the method.");
      assertThat(contains)
          .withFailMessage("Missing parameters warning should have triggered")
          .isTrue();
    } finally {
      System.setErr(currentErr);
      System.setProperty("strictParameterMatch", "false");
    }
  }

  @Test(dependsOnMethods = "testIfWarningsAreServed")
  public void testIfExceptionIsRaised() {
    try {
      System.setProperty("strictParameterMatch", "true");
      TestNG tng = create(GitHub128Sample.class);
      TestListenerAdapter listener = new TestListenerAdapter();
      tng.addListener(listener);
      tng.run();
      for (ITestResult each : listener.getFailedTests()) {
        assertThat((each.getThrowable() instanceof MethodMatcherException)).isTrue();
      }
      assertThat(listener.getFailedTests().size()).isEqualTo(2);
    } finally {
      System.setProperty("strictParameterMatch", "false");
    }
  }
}
