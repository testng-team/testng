package test.expectedexceptions.issue3784;

import org.testng.TestException;
import org.testng.annotations.Test;

public class TestClassSample {

  @Test(expectedExceptions = TestException.class)
  public void throwsTestException() {
    throw new TestException("thrown by the test");
  }

  @Test(expectedExceptions = TestException.class)
  public void throwsSubclassOfTestException() {
    throw new SubclassOfTestException();
  }

  @Test(expectedExceptions = TestException.class)
  public void throwsNothing() {}

  @Test(expectedExceptions = IllegalStateException.class)
  public void throwsTestExceptionWhenAnotherTypeIsExpected() {
    throw new TestException("thrown by the test");
  }

  public static class SubclassOfTestException extends TestException {
    public SubclassOfTestException() {
      super("thrown by the test");
    }
  }
}
