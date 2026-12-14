package org.testng.internal.objects.pojo;

import org.jspecify.annotations.Nullable;
import org.testng.IClass;

/**
 * The class of the object to create, and the test class that the object belongs to. Each value can
 * be {@code null}, but each caller in TestNG gives at least one.
 *
 * <p>The Guice dispenser looks for {@code @Guice} on the test class when there is one. It uses the
 * other class when there is not. When the raw class is {@code null}, the dispensers create the test
 * class itself.
 */
public class BasicAttributes {

  private final @Nullable IClass iClass;
  private final @Nullable Class<?> clazz;

  /**
   * Creates the attributes.
   *
   * @param iClass the test class, or {@code null}.
   * @param clazz the class of the object to create, or {@code null} to create the test class.
   */
  public BasicAttributes(@Nullable IClass iClass, @Nullable Class<?> clazz) {
    this.iClass = iClass;
    this.clazz = clazz;
  }

  /**
   * Returns the class of the object to create.
   *
   * @return the class, or {@code null} when the dispensers create the test class.
   */
  public @Nullable Class<?> getRawClass() {
    return clazz;
  }

  /**
   * Returns the test class that the object belongs to.
   *
   * @return the test class, or {@code null}.
   */
  public @Nullable IClass getTestClass() {
    return iClass;
  }
}
