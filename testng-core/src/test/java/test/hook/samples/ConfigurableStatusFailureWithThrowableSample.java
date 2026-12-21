package test.hook.samples;

import static test.hook.HookableTest.HOOK_INVOKED_ATTRIBUTE;

import org.testng.IConfigureCallBack;
import org.testng.ITestResult;
import org.testng.annotations.Test;

public class ConfigurableStatusFailureWithThrowableSample extends BaseConfigurableSample {

  @Override
  public void run(IConfigureCallBack callBack, ITestResult testResult) {
    testResult.setAttribute(HOOK_INVOKED_ATTRIBUTE, "true");
    // Not calling the callback. Mark the configuration method as failed, with a throwable.
    testResult.setStatus(ITestResult.FAILURE);
    testResult.setThrowable(new IllegalStateException("configuration marked as failed"));
  }

  @Test
  public void hookWasNotRun() {}
}
