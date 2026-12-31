package test.hook.samples;

import static test.hook.HookableTest.HOOK_INVOKED_ATTRIBUTE;

import org.testng.IConfigureCallBack;
import org.testng.ITestResult;
import org.testng.annotations.Test;

public class ConfigurableStatusFailureSample extends BaseConfigurableSample {

  @Override
  public void run(IConfigureCallBack callBack, ITestResult testResult) {
    testResult.setAttribute(HOOK_INVOKED_ATTRIBUTE, "true");
    // Not calling the callback. Mark the configuration method as failed.
    testResult.setStatus(ITestResult.FAILURE);
  }

  @Test
  public void hookWasNotRun() {}
}
