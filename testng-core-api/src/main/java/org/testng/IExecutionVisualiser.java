package org.testng;

/**
 * A listener that gets the graph of the test methods of a {@code <test>} while they run. The graph
 * shows which methods wait for which other methods.
 */
public interface IExecutionVisualiser extends ITestNGListener {
  /**
   * Called each time a test method of a {@code <test>} changes its status.
   *
   * @param dotDefinition the graph of the test methods of the {@code <test>}, in the <a
   *     href="https://graphviz.gitlab.io/_pages/doc/info/lang.html">DOT</a> format of Graphviz.
   */
  void consumeDotDefinition(String dotDefinition);
}
