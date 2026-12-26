/** An experimental TestNG listener that writes Open Test Reporting files. See GITHUB-3985. */
module org.testng.otr {
  requires transitive org.testng;
  // Not transitive: the API of this module has no type of Open Test Reporting.
  requires org.opentest4j.reporting.events;
  requires static org.jspecify;

  exports org.testng.otr;
}
