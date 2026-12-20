package org.testng.xml.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.testng.TestNGException;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/** Helpers that check, rename and build {@link XmlSuite} objects. */
public final class XmlSuiteUtils {

  private XmlSuiteUtils() {
    // No instances.
  }

  /**
   * Checks that no suite has two tests with the same name. It checks each suite and its child
   * suites. Two tests in different suites can have the same name.
   *
   * @param suites the suites to check
   * @throws TestNGException when a suite has two tests with the same name
   */
  public static void validateIfSuitesContainDuplicateTests(List<XmlSuite> suites) {
    for (XmlSuite suite : suites) {
      ensureNoDuplicateTestsArePresent(suite);
      validateIfSuitesContainDuplicateTests(suite.getChildSuites());
    }
  }

  /**
   * Renames suites so that no two have the same name. It covers each suite and its child suites, in
   * that order. A suite whose name is taken gets the first free name of {@code "<name> (0)"},
   * {@code "<name> (1)"}, and so on.
   *
   * @param suites the suites to rename
   */
  public static void adjustSuiteNamesToEnsureUniqueness(List<XmlSuite> suites) {
    adjustSuiteNamesToEnsureUniqueness(suites, new HashSet<>());
  }

  /**
   * Creates a suite named "Jar suite", with verbose level 0 and one test that holds the given
   * classes.
   *
   * @param classes the names of the classes
   * @return the new suite
   */
  public static XmlSuite newXmlSuiteUsing(List<String> classes) {
    XmlSuite xmlSuite = new XmlSuite();
    xmlSuite.setVerbose(0);
    xmlSuite.setName("Jar suite");
    XmlTest xmlTest = new XmlTest(xmlSuite);
    xmlTest.setXmlClasses(constructXmlClassesUsing(classes));
    return xmlSuite;
  }

  /**
   * Checks that the suite has no two tests with the same name. It does not check child suites.
   *
   * @param xmlSuite the suite to check
   * @throws TestNGException when the suite has two tests with the same name
   */
  static void ensureNoDuplicateTestsArePresent(XmlSuite xmlSuite) {
    Set<String> testNames = new HashSet<>();
    for (XmlTest test : xmlSuite.getTests()) {
      if (!testNames.add(test.getName())) {
        throw new TestNGException(
            "Two tests in the same suite ["
                + xmlSuite.getName()
                + "] "
                + "cannot have the same name: "
                + test.getName());
      }
    }
  }

  private static List<XmlClass> constructXmlClassesUsing(List<String> classes) {
    List<XmlClass> xmlClasses = new ArrayList<>();
    for (String cls : classes) {
      XmlClass xmlClass = new XmlClass(cls);
      xmlClasses.add(xmlClass);
    }
    return xmlClasses;
  }

  private static void adjustSuiteNamesToEnsureUniqueness(List<XmlSuite> suites, Set<String> names) {
    for (XmlSuite suite : suites) {
      String name = suite.getName();

      int count = 0;
      String tmpName = name;
      while (names.contains(tmpName)) {
        tmpName = name + " (" + count++ + ")";
      }

      if (count > 0) {
        suite.setName(tmpName);
        names.add(tmpName);
      } else {
        names.add(name);
      }

      adjustSuiteNamesToEnsureUniqueness(suite.getChildSuites(), names);
    }
  }
}
