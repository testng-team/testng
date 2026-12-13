package org.testng.internal.invokers;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.testng.IExpectedExceptionsHolder;
import org.testng.ITestNGMethod;
import org.testng.TestException;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.IAnnotationFinder;

/**
 * Decides whether an exception of a test method is one that its {@code @Test} expects. It reads the
 * {@code expectedExceptions} of the {@code @Test} of the method, or of its class. The {@link
 * IExpectedExceptionsHolder} decides whether the message of the exception matches.
 */
public class ExpectedExceptionsHolder {

  /** The finder that reads the {@code @Test} annotation. */
  protected final IAnnotationFinder finder;

  /** The test method. */
  protected final ITestNGMethod method;

  private final Class<?>[] expectedClasses;
  private final IExpectedExceptionsHolder holder;

  /**
   * Creates the holder, and reads the expected exception types of the method.
   *
   * @param finder the finder that reads the {@code @Test} annotation.
   * @param method the test method.
   * @param holder the object that decides whether the message of an exception matches.
   */
  protected ExpectedExceptionsHolder(
      IAnnotationFinder finder, ITestNGMethod method, IExpectedExceptionsHolder holder) {
    this.finder = finder;
    this.method = method;
    expectedClasses = findExpectedClasses(finder, method);
    this.holder = holder;
  }

  private static Class<?>[] findExpectedClasses(IAnnotationFinder finder, ITestNGMethod method) {
    ITestAnnotation testAnnotation = finder.findAnnotation(method, ITestAnnotation.class);
    if (testAnnotation != null) {
      return testAnnotation.getExpectedExceptions();
    }

    return new Class<?>[0];
  }

  /**
   * Returns whether the method expects an exception. It does when the class of the exception is one
   * of the expected types, or a subclass of one, and its message matches. An exception whose class
   * is exactly {@link TestException} never counts (GITHUB-3784).
   *
   * @param ite the exception that the method threw.
   * @return {@code true} when the method expects this exception. {@code false} when the method
   *     expects no exception.
   */
  public boolean isExpectedException(Throwable ite) {
    if (hasNoExpectedClasses()) {
      return false;
    }

    // This check is for the TestException that TestNG throws when an expected exception is not
    // thrown. TestNG creates that exception only after this check, so a TestException here comes
    // from the test (GITHUB-3784).
    if (ite.getClass() == TestException.class) {
      return false;
    }

    Class<?> realExceptionClass = ite.getClass();

    for (Class<?> exception : expectedClasses) {
      if (exception.isAssignableFrom(realExceptionClass) && holder.isThrowableMatching(ite)) {
        return true;
      }
    }

    return false;
  }

  /**
   * Returns the exception to report when the method throws an exception that it does not expect.
   *
   * @param ite the exception that the method threw.
   * @return {@code ite} when the method expects no exception. Otherwise a {@link TestException}
   *     that wraps {@code ite}. Its message names the expected types when the message of {@code
   *     ite} matches. It gives the message of the {@link IExpectedExceptionsHolder} when the
   *     message does not match.
   */
  public Throwable wrongException(Throwable ite) {
    if (hasNoExpectedClasses()) {
      return ite;
    }

    if (holder.isThrowableMatching(ite)) {
      return new TestException(
          "Expected exception of " + getExpectedExceptionsPluralize() + " but got " + ite, ite);
    } else {
      return new TestException(holder.getWrongExceptionMessage(ite), ite);
    }
  }

  /**
   * Returns the exception to report when the method throws no exception.
   *
   * @param testMethod the method to name in the message.
   * @return a {@link TestException} that names the expected types, or {@code null} when the method
   *     expects no exception.
   */
  public @Nullable TestException noException(ITestNGMethod testMethod) {
    if (hasNoExpectedClasses()) {
      return null;
    }
    return new TestException(
        "Method "
            + testMethod
            + " should have thrown an exception of "
            + getExpectedExceptionsPluralize());
  }

  private boolean hasNoExpectedClasses() {
    return expectedClasses == null || expectedClasses.length == 0;
  }

  private String getExpectedExceptionsPluralize() {
    StringBuilder sb = new StringBuilder();
    if (expectedClasses.length > 1) {
      sb.append("any of types ");
      sb.append(Arrays.toString(expectedClasses));
    } else {
      sb.append("type ");
      sb.append(expectedClasses[0]);
    }
    return sb.toString();
  }
}
