package org.testng.reporters;

/**
 * The names of the elements and attributes of a JUnit XML report. They follow {@code
 * org.apache.tools.ant.taskdefs.optional.junit.XMLConstants}, so that the Ant junitreport task can
 * read the reports of TestNG.
 */
public interface XMLConstants {
  /**
   * The name of the testsuites element, which holds the testsuite elements of a combined report.
   */
  String TESTSUITES = "testsuites";

  /** The name of the testsuite element. */
  String TESTSUITE = "testsuite";

  /** The name of the testcase element. */
  String TESTCASE = "testcase";

  /** The name of the error element. */
  String ERROR = "error";

  /** The name of the failure element. */
  String FAILURE = "failure";

  /**
   * The name of the skipped element of a testcase. {@link JUnitReportReporter} also uses it as an
   * attribute of a testsuite element.
   */
  String SKIPPED = "skipped";

  /** The name of the system-err element. */
  String SYSTEM_ERR = "system-err";

  /** The name of the system-out element. */
  String SYSTEM_OUT = "system-out";

  /** The name of the package attribute of a combined report. */
  String ATTR_PACKAGE = "package";

  /** The name of the name attribute of the property, testcase and testsuite elements. */
  String ATTR_NAME = "name";

  /** The name of the time attribute of the testcase and testsuite elements. */
  String ATTR_TIME = "time";

  /** The name of the errors attribute of a testsuite element. */
  String ATTR_ERRORS = "errors";

  /** The name of the failures attribute of a testsuite element. */
  String ATTR_FAILURES = "failures";

  /**
   * The name of the ignored attribute of a testsuite element. {@link JUnitXMLReporter} also uses it
   * as the name of an empty element in a testcase.
   */
  String ATTR_IGNORED = "ignored";

  /** The name of the tests attribute of a testsuite element. */
  String ATTR_TESTS = "tests";

  /** The name of the type attribute of the failure and error elements. */
  String ATTR_TYPE = "type";

  /** The name of the message attribute of the failure and error elements. */
  String ATTR_MESSAGE = "message";

  /** The name of the properties element. */
  String PROPERTIES = "properties";

  /** The name of the property element. */
  String PROPERTY = "property";

  /** The name of the value attribute of a property element. */
  String ATTR_VALUE = "value";

  /** The name of the classname attribute of a testcase element. */
  String ATTR_CLASSNAME = "classname";

  /** The name of the hostname attribute of a testsuite element. */
  String ATTR_HOSTNAME = "hostname";

  /** The name of the timestamp attribute of a testsuite element. */
  String ATTR_TIMESTAMP = "timestamp";
}
