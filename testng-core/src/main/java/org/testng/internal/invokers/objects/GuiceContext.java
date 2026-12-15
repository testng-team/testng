package org.testng.internal.invokers.objects;

import org.testng.IInjectorFactory;
import org.testng.internal.IConfiguration;
import org.testng.xml.XmlSuite;

/**
 * The Guice settings of a suite, and the injector factory of the run, for objects that TestNG
 * builds before a {@code <test>} runs. TestNG uses it to build listeners when no test context
 * exists yet.
 */
public class GuiceContext {

  private final String parentModule;
  private final String guiceStage;
  private final String name;
  private final IInjectorFactory injectorFactory;

  /**
   * Copies the Guice settings of a suite.
   *
   * @param s the suite. It gives the parent module, the Guice stage and the name.
   * @param cfg the configuration. It gives the injector factory.
   */
  public GuiceContext(XmlSuite s, IConfiguration cfg) {
    parentModule = s.getParentModule();
    guiceStage = s.getGuiceStage();
    name = s.getName();
    injectorFactory = cfg.getInjectorFactory();
  }

  /**
   * Returns the parent module of the suite.
   *
   * @return the class name of the module, as {@link XmlSuite#getParentModule()} gives it.
   */
  public String getParentModule() {
    return parentModule;
  }

  /**
   * Returns the Guice stage of the suite.
   *
   * @return the name of the stage, as {@link XmlSuite#getGuiceStage()} gives it.
   */
  public String getGuiceStage() {
    return guiceStage;
  }

  /**
   * Returns the name of the suite. TestNG uses it in an error message about the parent module.
   *
   * @return the name of the suite.
   */
  public String getName() {
    return name;
  }

  /**
   * Returns the factory that builds the Guice injectors.
   *
   * @return the injector factory of the configuration.
   */
  public IInjectorFactory getInjectorFactory() {
    return injectorFactory;
  }
}
