/**
 * TestNG, a testing framework.
 *
 * <p>This module exports the packages that the OSGi bundle exports. Some of them are internal, and
 * TestNG can change them in any release. They stay exported because tools use them: for example,
 * Maven Surefire implements {@code org.testng.internal.IResultListener}.
 *
 * <p>A test module opens its packages to {@code org.testng}. A test module that uses {@code @Guice}
 * also requires {@code com.google.guice}.
 */
module org.testng {
  requires java.desktop;
  requires java.logging;
  requires transitive java.xml;
  requires org.slf4j;
  // Not transitive: javac would then need both on the module path of every consumer.
  requires static org.jspecify;
  requires static com.google.guice;

  exports org.testng;
  exports org.testng.annotations;
  exports org.testng.collections;
  exports org.testng.internal;
  exports org.testng.internal.annotations;
  exports org.testng.internal.collections;
  exports org.testng.internal.invokers;
  exports org.testng.internal.invokers.objects;
  exports org.testng.internal.objects;
  exports org.testng.internal.objects.pojo;
  exports org.testng.internal.reflect;
  exports org.testng.internal.thread;
  exports org.testng.internal.thread.graph;
  exports org.testng.log;
  exports org.testng.log4testng;
  exports org.testng.reporters;
  exports org.testng.reporters.jq;
  exports org.testng.reporters.util;
  exports org.testng.thread;
  exports org.testng.util;
  exports org.testng.xml;
  exports org.testng.xml.internal;

  uses org.testng.IModule;
  uses org.testng.ITestNGCliRunner;
  uses org.testng.ITestNGListener;
  uses org.testng.xml.ISuiteParser;
}
