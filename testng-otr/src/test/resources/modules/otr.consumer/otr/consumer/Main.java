package otr.consumer;

import java.nio.file.Path;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.otr.OpenTestReportListener;

/** Runs its own test with the listener. The argument is the file of the report. */
public class Main {

  @Test
  public void passes() {}

  public static void main(String[] args) {
    if (!OpenTestReportListener.class.getModule().isNamed()) {
      throw new IllegalStateException("The listener is on the class path");
    }
    TestNG testng = new TestNG(false);
    testng.setTestClasses(new Class<?>[] {Main.class});
    testng.addListener(new OpenTestReportListener(Path.of(args[0])));
    testng.run();
    System.exit(testng.getStatus());
  }
}
