package org.testng;

import java.util.List;
import org.testng.xml.XmlSuite;

/**
 * A listener that can change the suites before TestNG runs them. It gets the {@link XmlSuite}
 * objects, so it can change a suite or a {@code <test>}.
 *
 * <p>TestNG calls this listener before it runs the suites. So the listener must reach TestNG before
 * the run, in one of these ways:
 *
 * <ul>
 *   <li>the {@code <listeners>} tag of a suite file;
 *   <li>the {@code -listener} option;
 *   <li>{@code TestNG.addListener};
 *   <li>{@link java.util.ServiceLoader}.
 * </ul>
 *
 * <p>TestNG does not call this listener when only a {@code @Listeners} annotation names it.
 */
public interface IAlterSuiteListener extends ITestNGListener {
  /**
   * Changes the suites of the run. The default does nothing.
   *
   * @param suites the suites of the run.
   */
  default void alter(List<XmlSuite> suites) {
    // not implemented
  }
}
