package org.testng.internal.thread.graph;

import java.util.ArrayList;
import java.util.List;
import org.testng.ISuite;
import org.testng.SuiteRunnerWorker;
import org.testng.internal.invokers.SuiteRunnerMap;
import org.testng.thread.IThreadWorkerFactory;
import org.testng.thread.IWorker;

/**
 * Creates a {@link SuiteRunnerWorker} for each suite.
 *
 * @author nullin
 */
public class SuiteWorkerFactory implements IThreadWorkerFactory<ISuite> {
  private Integer m_verbose;
  private String m_defaultSuiteName;
  private SuiteRunnerMap m_suiteRunnerMap;

  /**
   * Creates the factory.
   *
   * @param suiteRunnerMap the map that holds the runner of each suite.
   * @param verbose the verbose level that the workers use.
   * @param defaultSuiteName the default name of a suite.
   */
  public SuiteWorkerFactory(
      SuiteRunnerMap suiteRunnerMap, Integer verbose, String defaultSuiteName) {
    m_suiteRunnerMap = suiteRunnerMap;
    m_verbose = verbose;
    m_defaultSuiteName = defaultSuiteName;
  }

  /**
   * Creates a {@link SuiteRunnerWorker} for each suite.
   *
   * @param suites the suites.
   * @return the workers, in the order of the suites.
   */
  @Override
  public List<IWorker<ISuite>> createWorkers(List<ISuite> suites) {
    List<IWorker<ISuite>> suiteWorkers = new ArrayList<>();
    for (ISuite suiteRunner : suites) {
      @SuppressWarnings("removal")
      SuiteRunnerWorker worker =
          new SuiteRunnerWorker(suiteRunner, m_suiteRunnerMap, m_verbose, m_defaultSuiteName);
      suiteWorkers.add(worker);
    }
    return suiteWorkers;
  }
}
