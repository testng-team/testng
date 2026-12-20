package org.testng.xml;

import java.util.Collection;

/** Changes the suites that {@code Parser} returns, after it reads them. */
public interface IPostProcessor {

  /**
   * Changes the suites.
   *
   * @param suites the suites that {@code Parser} read. The list holds the root suite. Its child
   *     suites are in {@link XmlSuite#getChildSuites()}.
   * @return the suites that {@code Parser} returns
   */
  Collection<XmlSuite> process(Collection<XmlSuite> suites);
}
