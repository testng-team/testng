package org.testng;

import com.google.inject.Injector;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.xml.XmlSuite;

/**
 * A suite of tests, as TestNG runs it.
 *
 * @author Cedric Beust, Aug 6, 2004
 */
public interface ISuite extends IAttributes {

  /**
   * Returns the name of this suite.
   *
   * @return the name.
   */
  String getName();

  /**
   * Returns the results of this suite.
   *
   * @return the results of each {@code <test>}, by the name of the {@code <test>}.
   */
  Map<String, ISuiteResult> getResults();

  /**
   * Returns the object factory of this suite.
   *
   * @return the factory that creates the test instances, or {@code null} when there is none.
   */
  @Nullable
  ITestObjectFactory getObjectFactory();

  /**
   * Returns the directory for the reports of this suite.
   *
   * @return the path of the directory.
   */
  String getOutputDirectory();

  /**
   * Returns the {@code parallel} mode of this suite.
   *
   * @return the mode as text, for example {@code "none"} or {@code "methods"}.
   */
  String getParallel();

  /**
   * Returns the {@code parent-module} attribute of this suite.
   *
   * @return the class name of the parent Guice module. It can be an empty string.
   */
  String getParentModule();

  /**
   * Returns the {@code guice-stage} attribute of this suite.
   *
   * @return the name of the Guice stage. It can be an empty string.
   */
  String getGuiceStage();

  /**
   * Returns the value of a parameter of this suite.
   *
   * @param parameterName the name of the parameter.
   * @return the value, or {@code null} when the suite has no such parameter.
   */
  @Nullable
  String getParameter(String parameterName);

  /**
   * Returns the test methods of this suite by group.
   *
   * @return a map from the name of each group to the test methods in that group.
   */
  Map<String, Collection<ITestNGMethod>> getMethodsByGroups();

  /**
   * Returns the calls of the test methods and the configuration methods of this suite.
   *
   * @return the calls.
   */
  List<IInvokedMethod> getAllInvokedMethods();

  /**
   * Returns the methods that this suite left out of the run.
   *
   * @return the methods.
   */
  Collection<ITestNGMethod> getExcludedMethods();

  /** Runs this suite. */
  void run();

  /**
   * Returns the host that ran this suite.
   *
   * @return the host, or {@code null} when the suite ran in this process.
   */
  @Nullable
  String getHost();

  /**
   * Returns the run state of this suite.
   *
   * @return the state that all the tests of this suite share.
   */
  SuiteRunState getSuiteState();

  /**
   * Returns the object that reads the TestNG annotations.
   *
   * @return the annotation finder.
   */
  IAnnotationFinder getAnnotationFinder();

  /**
   * Returns the XML description of this suite.
   *
   * @return the XML suite.
   */
  XmlSuite getXmlSuite();

  /**
   * Adds a listener to this suite.
   *
   * @param listener the listener.
   */
  void addListener(ITestNGListener listener);

  /**
   * Returns the parent Guice injector of this suite.
   *
   * @return the injector, or {@code null} when TestNG has not created it yet.
   */
  @Nullable
  Injector getParentInjector();

  /**
   * Sets the parent Guice injector of this suite.
   *
   * @param injector the injector.
   */
  void setParentInjector(Injector injector);

  /**
   * Returns the test methods of this suite.
   *
   * @return the test methods of each {@code <test>} of this suite. A test method can run more than
   *     once, for example with a data provider. So the number of runs can be bigger than the size
   *     of this list.
   */
  List<ITestNGMethod> getAllMethods();
}
