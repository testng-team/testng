package org.testng;

import java.util.Map;

/**
 * The context that TestNG passes to {@link IMethodSelector#includeMethod} when it asks the method
 * selectors about a method.
 *
 * <p>Created on Jan 3, 2007
 *
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 */
public interface IMethodSelectorContext {

  /**
   * Tells if a selector stopped the search.
   *
   * @return {@code true} when TestNG does not ask the selectors after the current one.
   */
  boolean isStopped();

  /**
   * Sets whether TestNG asks the selectors after the current one.
   *
   * @param stopped {@code true} to stop the search. Then the answer of the current selector
   *     decides.
   */
  void setStopped(boolean stopped);

  /**
   * Returns a map that the selectors that get this context can use to pass values to each other.
   *
   * @return the map of this context.
   */
  Map<Object, Object> getUserData();
}
