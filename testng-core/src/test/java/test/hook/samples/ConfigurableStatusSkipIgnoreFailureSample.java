package test.hook.samples;

import org.testng.IConfigurable;
import org.testng.IConfigureCallBack;
import org.testng.ITestResult;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

public class ConfigurableStatusSkipIgnoreFailureSample implements IConfigurable {

  @BeforeClass(ignoreFailure = true)
  public void bc() {}

  @Override
  public void run(IConfigureCallBack callBack, ITestResult testResult) {
    // Not calling the callback. Mark the configuration method as skipped, as a thrown
    // SkipException from bc() would. ignoreFailure must still exempt the test method.
    testResult.setStatus(ITestResult.SKIP);
  }

  @Test
  public void hookWasRun() {}
}
