package org.testng;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * A graph of the units of work that TestNG runs, and of the order between them. TestNG uses it to
 * decide which work can run now.
 *
 * <p>A node is an {@link ISuite} or an {@link ITestNGMethod}. An edge makes one node wait for
 * another node.
 *
 * @param <T> the type of the nodes.
 */
public interface IDynamicGraph<T> {

  /**
   * Adds a node to the nodes with the status {@link Status#READY}.
   *
   * @param node the node.
   * @return true when the ready nodes did not have the node yet.
   */
  boolean addNode(T node);

  /**
   * Adds an edge that makes {@code from} wait for {@code to}.
   *
   * @param weight the weight of the edge. When no node can run, the graph can ignore the edges with
   *     the lowest weight.
   * @param from the node that waits.
   * @param to the node that has to finish first.
   */
  void addEdge(int weight, T from, T to);

  /**
   * Sets the listeners that get this graph in DOT format each time the status of a node changes.
   *
   * @param listener the listeners.
   */
  void setVisualisers(Set<IExecutionVisualiser> listener);

  /**
   * Adds an edge from {@code from} to each node in {@code tos}, with the same weight.
   *
   * @param weight the weight of each edge.
   * @param from the node that waits.
   * @param tos the nodes that have to finish first.
   */
  void addEdges(int weight, T from, Iterable<T> tos);

  /**
   * Returns the nodes that can run now.
   *
   * @return the ready nodes that can start now.
   */
  List<T> getFreeNodes();

  /**
   * Returns the nodes that {@code node} waits for. The default throws an exception.
   *
   * @param node the node.
   * @return the nodes that {@code node} waits for.
   * @throws UnsupportedOperationException when the implementation does not override this method.
   */
  default List<T> getUpstreamDependenciesFor(T node) {
    throw new UnsupportedOperationException("Pending implementation");
  }

  /**
   * Returns the nodes that wait for {@code node}.
   *
   * @param node the node.
   * @return the nodes that wait for {@code node}.
   */
  List<T> getDependenciesFor(T node);

  /**
   * Sets the status of each node in {@code nodes}.
   *
   * @param nodes the nodes.
   * @param status the new status.
   */
  void setStatus(Collection<T> nodes, Status status);

  /**
   * Sets the status of a node.
   *
   * @param node the node.
   * @param status the new status.
   */
  void setStatus(T node, Status status);

  /**
   * Returns the number of nodes, whatever their status.
   *
   * @return the number of nodes.
   */
  int getNodeCount();

  /**
   * Returns the number of nodes with a status.
   *
   * @param status the status.
   * @return the number of nodes with {@code status}.
   */
  int getNodeCountWithStatus(Status status);

  /**
   * Returns the nodes with a status.
   *
   * @param status the status.
   * @return the nodes with {@code status}.
   */
  Set<T> getNodesWithStatus(Status status);

  /**
   * Returns this graph in the DOT format of Graphviz.
   *
   * @return the graph in DOT format.
   */
  String toDot();

  /** The status of a node. */
  enum Status {
    /** The node waits to run. */
    READY,
    /** The node runs. */
    RUNNING,
    /** The node has finished. */
    FINISHED
  }
}
