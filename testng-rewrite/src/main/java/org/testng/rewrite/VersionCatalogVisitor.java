package org.testng.rewrite;

import java.util.HashSet;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.internal.ListUtils;
import org.openrewrite.toml.TomlIsoVisitor;
import org.openrewrite.toml.tree.Toml;

/** Changes the version of TestNG in a Gradle version catalog. */
final class VersionCatalogVisitor extends TomlIsoVisitor<ExecutionContext> {

  private static final String MODULE = "org.testng:testng";

  private final String version;

  VersionCatalogVisitor(String version) {
    this.version = version;
  }

  @Override
  public boolean isAcceptable(SourceFile file, ExecutionContext ctx) {
    return file.getSourcePath().toString().endsWith(".versions.toml")
        && super.isAcceptable(file, ctx);
  }

  @Override
  public Toml.Document visitDocument(Toml.Document document, ExecutionContext ctx) {
    // The names in [versions] that a library entry for TestNG uses.
    Set<String> references = new HashSet<>();
    Toml.Document libraries =
        edit(document, "libraries", entry -> upgradeLibrary(entry, references));
    return edit(
        libraries,
        "versions",
        entry -> references.contains(name(entry)) ? withVersion(entry) : entry);
  }

  private Toml.KeyValue upgradeLibrary(Toml.KeyValue library, Set<String> references) {
    String coordinates = text(library.getValue());
    if (coordinates != null) {
      return coordinates.startsWith(MODULE + ":")
              && UpgradeTestNG.isOlder(coordinates.substring(MODULE.length() + 1), version)
          ? library.withValue(literal(library.getValue(), MODULE + ":" + version))
          : library;
    }
    if (!(library.getValue() instanceof Toml.Table)) {
      return library;
    }
    Toml.Table table = (Toml.Table) library.getValue();
    boolean testng =
        MODULE.equals(value(table, "module"))
            || ("org.testng".equals(value(table, "group"))
                && "testng".equals(value(table, "name")));
    if (!testng) {
      return library;
    }
    String reference = value(table, "version.ref");
    if (reference != null) {
      references.add(reference);
    }
    return library.withValue(
        withEntries(table, entry -> "version".equals(name(entry)) ? withVersion(entry) : entry));
  }

  /** A rich version, such as a strict version, stays as it is. */
  private Toml.KeyValue withVersion(Toml.KeyValue entry) {
    String current = text(entry.getValue());
    return current != null && UpgradeTestNG.isOlder(current, version)
        ? entry.withValue(literal(entry.getValue(), version))
        : entry;
  }

  private static Toml.Document edit(
      Toml.Document document, String tableName, UnaryOperator<Toml.KeyValue> edit) {
    return document.withValues(
        ListUtils.map(
            document.getValues(),
            value -> {
              if (!(value instanceof Toml.Table)) {
                return value;
              }
              Toml.Table table = (Toml.Table) value;
              return table.getName() != null && table.getName().getName().equals(tableName)
                  ? withEntries(table, edit)
                  : value;
            }));
  }

  private static Toml.Table withEntries(Toml.Table table, UnaryOperator<Toml.KeyValue> edit) {
    return table.withValues(
        ListUtils.map(
            table.getValues(),
            value -> value instanceof Toml.KeyValue ? edit.apply((Toml.KeyValue) value) : value));
  }

  private static @Nullable String value(Toml.Table table, String name) {
    return table.getValues().stream()
        .filter(value -> value instanceof Toml.KeyValue)
        .map(value -> (Toml.KeyValue) value)
        .filter(entry -> name(entry).equals(name))
        .map(entry -> text(entry.getValue()))
        .findFirst()
        .orElse(null);
  }

  private static String name(Toml.KeyValue entry) {
    return entry.getKey() instanceof Toml.Identifier
        ? ((Toml.Identifier) entry.getKey()).getName()
        : "";
  }

  private static @Nullable String text(Toml value) {
    return value instanceof Toml.Literal && ((Toml.Literal) value).getValue() instanceof String
        ? (String) ((Toml.Literal) value).getValue()
        : null;
  }

  private static Toml literal(Toml value, String text) {
    Toml.Literal literal = (Toml.Literal) value;
    return literal.withValue(text).withSource('"' + text + '"');
  }
}
