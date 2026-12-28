/** The command line options of TestNG, for any command line parser. */
module org.testng.cli {
  // Transitive: a runner implements org.testng.ITestNGCliRunner, and CliOptions has types of
  // TestNG.
  requires transitive org.testng;
  requires static org.jspecify;

  exports org.testng.cli;
}
