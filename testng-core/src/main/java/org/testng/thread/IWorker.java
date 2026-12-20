package org.testng.thread;

import java.util.List;

/**
 * A runnable that runs some tasks, for example the nodes of a graph. An {@link
 * IThreadWorkerFactory} can create workers.
 *
 * <p>The default methods are for thread affinity, which {@code
 * RuntimeBehavior.enforceThreadAffinity()} turns on. {@code GraphOrchestrator} reads and passes on
 * the thread ids. The worker itself must check the thread. With the default methods, a worker gets
 * no thread affinity.
 *
 * @param <T> the type of the nodes.
 */
public interface IWorker<T> extends Runnable, Comparable<IWorker<T>> {

  /**
   * Returns the nodes of this worker.
   *
   * @return the nodes.
   */
  List<T> getTasks();

  /**
   * Returns the time-out of this worker.
   *
   * @return the time-out.
   */
  long getTimeOut();

  /**
   * Returns the priority of this worker.
   *
   * @return the priority.
   */
  int getPriority();

  /**
   * Returns the id of the thread that called {@link #run()} on this worker.
   *
   * @return the id. Before {@link #run()}, the value depends on the class. The default returns -1.
   */
  default long getCurrentThreadId() {
    return -1;
  }

  /**
   * Sets the id of the thread that this worker must run on. The default does nothing.
   *
   * @param threadIdToRunOn the id of the thread.
   */
  default void setThreadIdToRunOn(long threadIdToRunOn) {}

  /**
   * Returns the id of the thread that this worker must run on.
   *
   * @return the id. The default returns -1.
   */
  default long getThreadIdToRunOn() {
    return -1;
  }

  /**
   * Returns whether this worker is complete. With thread affinity on, {@code GraphOrchestrator}
   * makes the nodes of a worker that is not complete ready to run again.
   *
   * @return {@code false} when the worker chose not to run its nodes, so that they run again later.
   *     The default returns {@code true}.
   */
  default boolean completed() {
    return true;
  }
}
