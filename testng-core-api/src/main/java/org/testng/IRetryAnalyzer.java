package org.testng;

/**
 * Decides whether TestNG tries a failed test method again.
 *
 * <p>TestNG asks the analyzer when a test method fails. When the analyzer returns {@code true},
 * TestNG reports the failed try as skipped, and tries to run the method again. TestNG can ask one
 * analyzer about several tries, so an analyzer can count them. Which tries share an analyzer
 * depends on the parameters of the method and on how TestNG runs it (GITHUB-3909).
 *
 * @author tocman@gmail.com (Jeremie Lenfant-Engelmann)
 */
public interface IRetryAnalyzer {

  /**
   * Tells if TestNG tries the test method again.
   *
   * @param result the result of the try that failed.
   * @return {@code true} to try the test method again.
   */
  boolean retry(ITestResult result);
}
