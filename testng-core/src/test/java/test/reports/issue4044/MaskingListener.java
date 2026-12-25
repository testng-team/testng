package test.reports.issue4044;

import java.util.function.Consumer;
import org.testng.IConfigurationListener;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestListener;
import org.testng.ITestResult;

/** Hides the password of {@link LoginSample} in one event of the test method. */
class MaskingListener implements ITestListener, IInvokedMethodListener, IConfigurationListener {

  static final String MASK = "a-hidden-value";

  enum Event {
    TEST_START,
    BEFORE_INVOCATION,
    TEST_SUCCESS
  }

  private final Event event;
  private final Consumer<ITestResult> mask;

  MaskingListener(Event event, Consumer<ITestResult> mask) {
    this.event = event;
    this.mask = mask;
  }

  @Override
  public void onTestStart(ITestResult result) {
    maskIn(Event.TEST_START, result);
  }

  @Override
  public void beforeInvocation(IInvokedMethod method, ITestResult result) {
    if (method.isTestMethod()) {
      maskIn(Event.BEFORE_INVOCATION, result);
    }
  }

  @Override
  public void onTestSuccess(ITestResult result) {
    maskIn(Event.TEST_SUCCESS, result);
  }

  /** The configuration method gets the row as one value, an array. */
  @Override
  public void beforeConfiguration(ITestResult result) {
    result.setParameters(new Object[] {MASK});
  }

  private void maskIn(Event current, ITestResult result) {
    if (current == event) {
      mask.accept(result);
    }
  }
}
