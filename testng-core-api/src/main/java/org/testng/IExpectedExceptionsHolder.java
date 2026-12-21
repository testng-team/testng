package org.testng;

/**
 * Checks an exception that a test method throws, in addition to the {@code expectedExceptions} of
 * its {@code @Test}. The holder of TestNG checks the message of the exception against {@code
 * expectedExceptionsMessageRegExp}.
 */
public interface IExpectedExceptionsHolder {

  /**
   * Returns the message of the failure when the exception does not match.
   *
   * @param ite the exception that the test method threw.
   * @return the message that the result of the test method shows.
   */
  String getWrongExceptionMessage(Throwable ite);

  /**
   * Tells whether an exception matches the check of this holder.
   *
   * @param ite the exception that the test method threw.
   * @return true when the exception matches.
   */
  boolean isThrowableMatching(Throwable ite);
}
