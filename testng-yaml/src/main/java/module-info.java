/**
 * Reads and writes the YAML suite files of TestNG. TestNG finds the parser as a service, so a
 * module that only runs such files does not require this one.
 */
module org.testng.yaml {
  requires transitive org.testng;
  // Not transitive: the API of this module has no type of SnakeYAML.
  requires org.yaml.snakeyaml;
  requires static org.jspecify;

  exports org.testng.yaml;

  provides org.testng.xml.ISuiteParser with
      org.testng.yaml.YamlParser;
}
