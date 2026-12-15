package org.testng.internal.invokers;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.ISuite;
import org.testng.TestNGException;
import org.testng.xml.XmlSuite;

/** The suite runners of a TestNG run, by the name of the suite. */
public class SuiteRunnerMap {

  private final Map<String, ISuite> m_map = new HashMap<>();

  /**
   * Adds the runner of a suite.
   *
   * @param xmlSuite the suite.
   * @param suite the runner.
   * @throws TestNGException when the map already has a runner for a suite of that name.
   */
  public void put(XmlSuite xmlSuite, ISuite suite) {
    final String name = xmlSuite.getName();
    if (m_map.containsKey(name)) {
      throw new TestNGException("SuiteRunnerMap already have runner for suite " + name);
    }
    m_map.put(name, suite);
  }

  /**
   * Returns the runner of a suite, by the name of the suite.
   *
   * @param xmlSuite the suite.
   * @return the runner, or {@code null} when the map has none.
   */
  public @Nullable ISuite get(XmlSuite xmlSuite) {
    return m_map.get(xmlSuite.getName());
  }

  /**
   * Returns the runner of a suite. {@code TestNG.createSuiteRunners} puts a runner here for each
   * suite before TestNG reads the map.
   *
   * @param xmlSuite the suite.
   * @return the runner.
   * @throws NullPointerException when the map has no runner for the suite.
   */
  public ISuite require(XmlSuite xmlSuite) {
    return Objects.requireNonNull(get(xmlSuite), "every suite has a runner in the map");
  }

  /**
   * Returns the runners.
   *
   * @return the runners.
   */
  public Collection<ISuite> values() {
    return m_map.values();
  }
}
