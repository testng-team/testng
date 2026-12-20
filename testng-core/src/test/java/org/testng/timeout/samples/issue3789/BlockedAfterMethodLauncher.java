package org.testng.timeout.samples.issue3789;

import java.util.Collections;
import org.testng.TestNG;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlSuite.ParallelMode;
import org.testng.xml.XmlTest;

/**
 * Runs {@link BlockedAfterMethodSample} in a {@code <test>} named {@value #TEST_NAME}, under {@code
 * parallel="tests"} with a suite time-out of {@value #TIME_OUT_MILLIS} ms, and exits with the
 * status of the run.
 *
 * <p>{@code Issue3789Test} starts this class in a child Java virtual machine (JVM), to read what
 * TestNG logs. {@code System.exit} ends the blocked {@code @AfterMethod}.
 */
public class BlockedAfterMethodLauncher {

  public static final String TEST_NAME = "blocked-after-method";
  public static final long TIME_OUT_MILLIS = 500;

  public static void main(String[] args) {
    XmlSuite suite = new XmlSuite();
    suite.setName("issue3789-log");
    suite.setParallel(ParallelMode.TESTS);
    suite.setThreadCount(2);
    suite.setTimeOut(Long.toString(TIME_OUT_MILLIS));
    XmlTest test = new XmlTest(suite);
    test.setName(TEST_NAME);
    test.setXmlClasses(
        Collections.singletonList(new XmlClass(BlockedAfterMethodSample.class.getName())));

    TestNG testng = new TestNG();
    testng.setUseDefaultListeners(false);
    testng.setOutputDirectory(args[0]);
    testng.setXmlSuites(Collections.singletonList(suite));
    testng.run();
    System.exit(testng.getStatus());
  }
}
