package org.testng.internal.instance;

import org.testng.ITestObjectFactory;

/**
 * The {@link ITestObjectFactory} that the {@code TestNG} class starts with. It adds nothing,
 * because the interface already has the default behavior. It is a named class and not an anonymous
 * one, so that the type of the factory is easy to find.
 */
public class DefaultTestObjectFactory implements ITestObjectFactory {}
