package org.testng;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Named values that user code can attach to an object. {@link ITestResult}, {@link ITestContext}
 * and {@link ISuite} extend this interface.
 */
public interface IAttributes {
  /**
   * Returns the value of an attribute.
   *
   * @param name the name of the attribute.
   * @return the value, or {@code null} when no attribute has that name.
   */
  @Nullable
  Object getAttribute(String name);

  /**
   * Sets the value of an attribute. It replaces the value that the attribute had.
   *
   * @param name the name of the attribute.
   * @param value the value.
   */
  void setAttribute(String name, Object value);

  /**
   * Returns the names of the attributes.
   *
   * @return the names.
   */
  Set<String> getAttributeNames();

  /**
   * Removes an attribute.
   *
   * @param name the name of the attribute.
   * @return the value that the attribute had, or {@code null} when no attribute had that name.
   */
  @Nullable
  Object removeAttribute(String name);
}
