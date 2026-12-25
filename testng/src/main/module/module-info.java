/**
 * TestNG, a testing framework.
 *
 * <p>This module exports the public packages, and only two internal ones. TestNG can change these two
 * in any release.
 *
 * <p>{@code org.testng.internal} and {@code org.testng.internal.annotations} have types that the
 * public API uses, such as {@code ConstructorOrMethod}, {@code IConfiguration} and {@code
 * IAnnotationFinder}. Maven Surefire 3.5 and older also implements {@code
 * org.testng.internal.IResultListener}. GITHUB-4028 lists each use, and tracks the replacements that
 * let a later release close both packages.
 *
 * <p>Code that needs another internal package adds it with the {@code --add-exports} option.
 *
 * <p>A test module opens its packages to {@code org.testng}. A test module that uses {@code @Guice}
 * also requires {@code com.google.guice}.
 */
@SuppressWarnings("module") // The build compiles this file without org.testng.cli.
module org.testng {
  // IReporterConfig sets the properties of a reporter with java.beans.
  requires java.desktop;
  // Transitive: org.testng.log.TextFormatter extends a class of java.util.logging.
  requires transitive java.logging;
  // Transitive: org.testng.xml.XMLParser and TestNGContentHandler use the SAX types.
  requires transitive java.xml;
  requires org.slf4j;
  // Not transitive: javac would then need both on the module path of every consumer.
  requires static org.jspecify;
  requires static com.google.guice;

  exports org.testng;
  exports org.testng.annotations;
  exports org.testng.collections;
  exports org.testng.log;
  exports org.testng.log4testng;
  exports org.testng.reporters;
  exports org.testng.reporters.jq;
  exports org.testng.reporters.util;
  exports org.testng.thread;
  exports org.testng.util;
  exports org.testng.xml;

  // Temporary compatibility exports, for internal types that the public API exposes. Maven Surefire
  // 3.5 and older also needs them. GITHUB-4028 has the migration plan.
  exports org.testng.internal;
  exports org.testng.internal.annotations;

  // The converter calls the suite parser.
  exports org.testng.xml.internal to
      org.testng.cli;

  uses org.testng.IModule;
  uses org.testng.ITestNGCliRunner;
  uses org.testng.ITestNGListener;
  uses org.testng.xml.ISuiteParser;
}
