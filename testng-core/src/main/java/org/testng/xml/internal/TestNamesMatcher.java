package org.testng.xml.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.log4testng.Logger;
import org.testng.util.Strings;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Keeps the tests of a suite whose names match the names that {@code -testnames} gives. A name
 * between slashes, such as {@code /smoke.*}{@code /}, is a regular expression.
 *
 * <p>It searches the suite and its child suites. For each suite with a matching test, it keeps a
 * clone that holds only the matching tests. The clone shares its list of tests with the original
 * suite, so the original suite also keeps only the matching tests. With {@code
 * -ignoreMissedTestNames}, a name that matches no test gives a warning instead of an error, as long
 * as some other name matches.
 */
public final class TestNamesMatcher {

  private static final Logger LOGGER = Logger.getLogger(TestNamesMatcher.class);

  private final List<XmlSuite> cloneSuites = new ArrayList<>();
  private final List<String> matchedTestNames = new ArrayList<>();
  private final List<XmlTest> matchedTests = new ArrayList<>();
  private final List<String> testNames;
  private final boolean ignoreMissedTestNames;

  /**
   * Finds the matching tests. {@link #validateMissMatchedTestNames()} then treats a name that
   * matches no test as an error.
   *
   * @param xmlSuite the suite to search, with its child suites
   * @param testNames the names to match
   * @throws TestNGException when the list is empty or holds only blank names
   */
  public TestNamesMatcher(XmlSuite xmlSuite, List<String> testNames) {
    this(xmlSuite, testNames, false);
  }

  /**
   * Finds the matching tests.
   *
   * @param xmlSuite the suite to search, with its child suites
   * @param testNames the names to match
   * @param ignoreMissedTestNames true to give a warning, not an error, for a name that matches no
   *     test, as long as some other name matches
   * @throws TestNGException when the list is empty or holds only blank names
   */
  public TestNamesMatcher(
      XmlSuite xmlSuite, List<String> testNames, boolean ignoreMissedTestNames) {
    this.testNames = testNames;
    this.ignoreMissedTestNames = ignoreMissedTestNames;
    cloneIfContainsTestsWithNamesMatchingAny(xmlSuite, this.testNames);
  }

  /**
   * Searches a suite and its child suites for tests with the given names.
   *
   * @param xmlSuite the suite to search
   * @param testNames the names to match
   */
  private void cloneIfContainsTestsWithNamesMatchingAny(XmlSuite xmlSuite, List<String> testNames) {
    if (Strings.isBlankStringList(testNames)) {
      throw new TestNGException("Please provide a valid list of names to check.");
    }

    // Search the suite itself first.
    addIfNotNull(cloneIfSuiteContainTestsWithNamesMatchingAny(xmlSuite));

    // Then search each child suite.
    for (XmlSuite suite : xmlSuite.getChildSuites()) {
      cloneIfContainsTestsWithNamesMatchingAny(suite, testNames);
    }
  }

  /**
   * Returns the clones of the suites that have a matching test.
   *
   * @return a clone of each suite with at least one matching test. Each clone holds only the
   *     matching tests of its suite. See the class javadoc about the original suite.
   */
  public List<XmlSuite> getSuitesMatchingTestNames() {
    return cloneSuites;
  }

  /**
   * Checks that each given name matches a test.
   *
   * <p>When a name matches no test, this method throws. With {@code ignoreMissedTestNames}, it logs
   * a warning instead, as long as some other name matches a test.
   *
   * @return true when every name matches, or when the missed names are ignored. False when no name
   *     is missed and no test matched.
   * @throws TestNGException when a name matches no test, unless the missed names are ignored and
   *     some other name matches a test
   */
  public boolean validateMissMatchedTestNames() {
    final List<String> missedTestNames = getMissedTestNames();
    if (!missedTestNames.isEmpty()) {
      final String errMsg = "The test(s) <" + missedTestNames + "> cannot be found in suite.";
      if (ignoreMissedTestNames && !matchedTestNames.isEmpty()) {
        LOGGER.warn(errMsg);
        return true;
      } else {
        throw new TestNGException(errMsg);
      }
    }
    return missedTestNames.isEmpty() && !matchedTestNames.isEmpty();
  }

  /**
   * Returns the given names that match no test.
   *
   * @return a new list with each given name that matches no test
   */
  public List<String> getMissedTestNames() {
    List<String> missedTestNames = new ArrayList<>();
    missedTestNames.addAll(testNames);
    missedTestNames.removeIf(
        regex ->
            matchedTestNames.contains(regex)
                || matchedTestNames.stream()
                    .anyMatch(
                        name -> {
                          if (regex.startsWith("/") && regex.endsWith("/")) {
                            String trimmedRegex = regex.substring(1, regex.length() - 1);
                            return Pattern.matches(trimmedRegex, name);
                          }
                          return false;
                        }));
    return missedTestNames;
  }

  /**
   * Returns the tests whose names match.
   *
   * @return the matching tests of the suite and its child suites
   */
  public List<XmlTest> getMatchedTests() {
    return matchedTests;
  }

  private void addIfNotNull(@Nullable XmlSuite xmlSuite) {
    if (xmlSuite != null) {
      cloneSuites.add(xmlSuite);
    }
  }

  private @Nullable XmlSuite cloneIfSuiteContainTestsWithNamesMatchingAny(XmlSuite suite) {
    List<XmlTest> tests = new ArrayList<>();
    for (XmlTest xt : suite.getTests()) {
      if (xt.nameMatchesAny(testNames)) {
        tests.add(xt);
        matchedTestNames.add(xt.getName());
        matchedTests.add(xt);
      }
    }
    if (tests.isEmpty()) {
      return null;
    }
    return cleanClone(suite, tests);
  }

  private static XmlSuite cleanClone(XmlSuite xmlSuite, List<XmlTest> tests) {
    XmlSuite result = (XmlSuite) xmlSuite.clone();
    result.getTests().clear();
    result.getTests().addAll(tests);
    return result;
  }
}
