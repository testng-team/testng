package test.hook.issue3788;

import org.testng.IHookCallBack;
import org.testng.IHookable;
import org.testng.ITestResult;
import org.testng.annotations.Test;

public class TestClassSample implements IHookable {

  @Override
  public void run(IHookCallBack callBack, ITestResult testResult) {
    // Never calls the test method.
  }

  @Test(timeOut = 10_000)
  public void withTimeOut() {}

  @Test
  public void withoutTimeOut() {}
}
