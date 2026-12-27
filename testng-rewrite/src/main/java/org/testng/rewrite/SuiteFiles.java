package org.testng.rewrite;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.openrewrite.SourceFile;
import org.openrewrite.xml.tree.Xml;
import org.openrewrite.yaml.tree.Yaml;

/** Recognizes the suite files of TestNG among the files of a project. */
final class SuiteFiles {

  private static final Set<String> PACKAGES = Set.of("packages", "xmlPackages");
  private static final Set<String> CLASSES = Set.of("classes", "xmlClasses");

  private SuiteFiles() {}

  static boolean isYamlSuite(SourceFile file) {
    return file instanceof Yaml.Documents && isSuite((Yaml.Documents) file);
  }

  static boolean hasScript(SourceFile file) {
    return file instanceof Xml.Document
        ? hasScript((Xml.Document) file)
        : isYamlSuite(file) && hasScript((Yaml.Documents) file);
  }

  /**
   * Many tools have YAML files with a {@code tests} key. So a suite also has to select classes or
   * packages, or to name other suite files.
   */
  private static boolean isSuite(Yaml.Documents documents) {
    if (documents.getDocuments().size() != 1) {
      return false;
    }
    Yaml.Block suite = documents.getDocuments().get(0).getBlock();
    if (value(suite, Set.of("name")) == null) {
      return false;
    }
    if (!items(suite, "suiteFiles").isEmpty()) {
      return true;
    }
    List<Yaml.Block> tests = items(suite, "tests");
    return !tests.isEmpty()
        && (value(suite, PACKAGES) != null
            || tests.stream()
                .anyMatch(test -> value(test, PACKAGES) != null || value(test, CLASSES) != null));
  }

  private static boolean hasScript(Yaml.Documents documents) {
    Yaml.Block suite = documents.getDocuments().get(0).getBlock();
    return selectsWithScript(suite)
        || items(suite, "tests").stream().anyMatch(SuiteFiles::selectsWithScript);
  }

  private static boolean selectsWithScript(Yaml.Block suiteOrTest) {
    return items(suiteOrTest, "methodSelectors").stream()
        .anyMatch(selector -> value(selector, Set.of("expression")) != null);
  }

  private static List<Yaml.Block> items(Yaml.Block block, String key) {
    Yaml.Block value = value(block, Set.of(key));
    return value instanceof Yaml.Sequence
        ? ((Yaml.Sequence) value)
            .getEntries().stream().map(Yaml.Sequence.Entry::getBlock).collect(Collectors.toList())
        : List.of();
  }

  private static Yaml.@Nullable Block value(Yaml.Block block, Set<String> keys) {
    if (!(block instanceof Yaml.Mapping)) {
      return null;
    }
    return ((Yaml.Mapping) block)
        .getEntries().stream()
            .filter(entry -> keys.contains(entry.getKey().getValue()))
            .map(Yaml.Mapping.Entry::getValue)
            .findFirst()
            .orElse(null);
  }

  private static boolean hasScript(Xml.Document document) {
    Xml.Tag suite = document.getRoot();
    return "suite".equals(suite.getName())
        && (selectsWithScript(suite)
            || suite.getChildren("test").stream().anyMatch(SuiteFiles::selectsWithScript));
  }

  private static boolean selectsWithScript(Xml.Tag suiteOrTest) {
    return suiteOrTest.getChildren("method-selectors").stream()
        .flatMap(selectors -> selectors.getChildren("method-selector").stream())
        .anyMatch(selector -> selector.getChild("script").isPresent());
  }
}
