package com.example.ide;

import java.util.List;
import org.testng.IAlterSuiteListener;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Starts TestNG as an IDE does. It has its own launch arguments, {@code key=value}, and its own
 * output. It uses only the public API of {@code testng.jar}: no command line options of TestNG and
 * no parser.
 */
public final class Launcher {

  private Launcher() {}

  public static void main(String[] args) throws Exception {
    TestNG testng = new TestNG(false);
    testng.addListener(new ResultPrinter());
    for (String arg : args) {
      int separator = arg.indexOf('=');
      configure(testng, arg.substring(0, separator), arg.substring(separator + 1));
    }
    System.out.println("CONFIGURED");
    try {
      testng.run();
    } catch (TestNGException e) {
      System.out.println("CANNOT RUN: " + e.getMessage());
    }
    // This line also shows that TestNG did not end the JVM.
    System.out.println("STATUS " + testng.getStatus());
  }

  private static void configure(TestNG testng, String key, String value) throws Exception {
    List<String> values = List.of(value.split(","));
    switch (key) {
      case "classes" -> testng.setTestClasses(load(values));
      case "methods" -> testng.setCommandLineMethods(values);
      case "suites" -> testng.setTestSuites(values);
      case "generated" -> testng.setXmlSuites(List.of(suiteOf(value)));
      case "groups" -> testng.setGroups(value);
      case "excludedGroups" -> testng.setExcludedGroups(value);
      case "invocation" -> testng.addListener(new OnlyInvocation(Integer.parseInt(value)));
      case "listener" ->
          testng.setListenerClasses(
              List.of(Class.forName(value).asSubclass(ITestNGListener.class)));
      case "threads" -> {
        testng.setParallel(XmlSuite.ParallelMode.METHODS);
        testng.setThreadCount(Integer.parseInt(value));
      }
      case "configFailurePolicy" ->
          testng.setConfigFailurePolicy(XmlSuite.FailurePolicy.getValidPolicy(value));
      case "brokenDataProvider" -> testng.propagateDataProviderFailureAsTestFailure();
      case "reports" -> {
        testng.setUseDefaultListeners(true);
        testng.setOutputDirectory(value);
      }
      default -> throw new IllegalArgumentException(key);
    }
  }

  private static Class<?>[] load(List<String> names) throws ClassNotFoundException {
    Class<?>[] classes = new Class<?>[names.size()];
    for (int i = 0; i < classes.length; i++) {
      classes[i] = Class.forName(names.get(i));
    }
    return classes;
  }

  /** Builds a suite in memory, with one method of one class and a parameter. */
  private static XmlSuite suiteOf(String method) {
    int dot = method.lastIndexOf('.');
    XmlSuite suite = new XmlSuite();
    suite.setName("generated");
    XmlTest test = new XmlTest(suite);
    test.setName("generated");
    test.addParameter("browser", "firefox");
    // The last argument leaves the class unloaded until the run.
    XmlClass xmlClass = new XmlClass(method.substring(0, dot), 0, false);
    xmlClass.setIncludedMethods(List.of(new XmlInclude(method.substring(dot + 1))));
    test.setXmlClasses(List.of(xmlClass));
    return suite;
  }

  /**
   * Keeps one invocation of each selected method. TestNG calls it after it reads the suite files,
   * so a launcher does not need the protected field {@code TestNG.m_suites}.
   */
  private record OnlyInvocation(int number) implements IAlterSuiteListener {

    @Override
    public void alter(List<XmlSuite> suites) {
      for (XmlSuite suite : suites) {
        for (XmlTest test : suite.getTests()) {
          for (XmlClass xmlClass : test.getXmlClasses()) {
            xmlClass.setIncludedMethods(
                xmlClass.getIncludedMethods().stream()
                    .map(
                        include ->
                            new XmlInclude(
                                include.getName(), List.of(number), include.getIndex()))
                    .toList());
          }
        }
        alter(suite.getChildSuites());
      }
    }
  }
}
