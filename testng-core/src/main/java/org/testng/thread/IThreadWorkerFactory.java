package org.testng.thread;

import java.util.List;

/**
 * A factory that creates the workers for the free nodes of a graph. For example, {@code
 * GraphOrchestrator} calls it, and then gives the workers to its executor.
 *
 * @param <T> the type of the nodes.
 */
public interface IThreadWorkerFactory<T> {

  /**
   * Creates the workers for some nodes. The number of workers can differ from the number of nodes.
   *
   * @param freeNodes the nodes to run.
   * @return the workers.
   */
  List<IWorker<T>> createWorkers(List<T> freeNodes);
}
