package org.testng.internal.objects.pojo;

import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.internal.invokers.objects.GuiceContext;

/**
 * What an {@code IObjectDispenser} needs to create an object: the classes, the test context or the
 * suite settings, and the details for a test class.
 */
public class CreationAttributes {

  private final BasicAttributes basic;
  private final @Nullable DetailedAttributes detailed;
  private final @Nullable ITestContext context;
  private final @Nullable GuiceContext suiteContext;

  /**
   * Creates the attributes for an object that belongs to a {@code <test>}.
   *
   * @param ctx the context of the {@code <test>}. The Guice dispenser needs it when the class has
   *     {@code @Guice}.
   * @param basic the classes.
   * @param detailed the details for a test class, or {@code null} for any other object.
   */
  public CreationAttributes(
      @Nullable ITestContext ctx, BasicAttributes basic, @Nullable DetailedAttributes detailed) {
    this.basic = basic;
    this.detailed = detailed;
    this.context = ctx;
    this.suiteContext = null;
  }

  /**
   * Creates the attributes for an object that TestNG creates before a {@code <test>} runs, such as
   * a listener of the {@code TestNG} class.
   *
   * @param basic the classes.
   * @param suiteContext the Guice settings of the suite.
   */
  public CreationAttributes(BasicAttributes basic, GuiceContext suiteContext) {
    this.basic = basic;
    this.detailed = null;
    this.context = null;
    this.suiteContext = suiteContext;
  }

  /**
   * Returns the details for a test class.
   *
   * @return the details, or {@code null} when the object is not a test class.
   */
  public @Nullable DetailedAttributes getDetailedAttributes() {
    return detailed;
  }

  /**
   * Returns the classes.
   *
   * @return the classes.
   */
  public BasicAttributes getBasicAttributes() {
    return basic;
  }

  /**
   * Returns the context of the {@code <test>}.
   *
   * @return the context, or {@code null} when the attributes were created without one.
   */
  public @Nullable ITestContext getContext() {
    return context;
  }

  /**
   * Returns the Guice settings of the suite.
   *
   * @return the settings, or {@code null} when the attributes were created with the constructor
   *     that takes a test context.
   */
  public @Nullable GuiceContext getSuiteContext() {
    return suiteContext;
  }
}
