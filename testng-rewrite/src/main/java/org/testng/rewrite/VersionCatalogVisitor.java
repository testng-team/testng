package org.testng.rewrite;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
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
  private static final String EXTENSION = ".versions.toml";
  private static final String REFERENCE = "version.ref";

  private final String version;

  VersionCatalogVisitor(String version) {
    this.version = version;
  }

  @Override
  public boolean isAcceptable(SourceFile file, ExecutionContext ctx) {
    return file.getSourcePath().toString().endsWith(EXTENSION) && super.isAcceptable(file, ctx);
  }

  @Override
  public Toml.Document visitDocument(Toml.Document document, ExecutionContext ctx) {
    // The names in [versions] that TestNG uses, and those that something else uses.
    Set<String> references = new HashSet<>();
    Set<String> others = new HashSet<>();
    Set<String> older = new HashSet<>();
    read(
        document, "libraries", entry -> addReference(entry, isTestNG(entry) ? references : others));
    read(document, "plugins", entry -> addReference(entry, others));
    read(
        document,
        "versions",
        entry -> {
          String current = text(entry.getValue());
          if (current != null && UpgradeTestNG.isOlder(current, version)) {
            older.add(name(entry));
          }
        });
    Toml.Document libraries =
        edit(
            document,
            "libraries",
            entry -> isTestNG(entry) ? upgradeLibrary(entry, others, older) : entry);
    return edit(
        libraries,
        "versions",
        entry ->
            references.contains(name(entry)) && !others.contains(name(entry))
                ? withVersion(entry)
                : entry);
  }

  /** The names that the build scripts give to TestNG, such as {@code libs.testng}. */
  static Set<String> testngAccessors(Toml.Document catalog) {
    String file = catalog.getSourcePath().getFileName().toString();
    String name = file.substring(0, file.length() - EXTENSION.length());
    Set<String> accessors = new HashSet<>();
    read(
        catalog,
        "libraries",
        entry -> {
          if (isTestNG(entry)) {
            accessors.add(name + "." + name(entry).replaceAll("[-_]", "."));
          }
        });
    return accessors;
  }

  private static boolean isTestNG(Toml.KeyValue library) {
    String coordinates = text(library.getValue());
    if (coordinates != null) {
      return coordinates.startsWith(MODULE + ":");
    }
    if (!(library.getValue() instanceof Toml.Table)) {
      return false;
    }
    Toml.Table table = (Toml.Table) library.getValue();
    return MODULE.equals(value(table, "module"))
        || ("org.testng".equals(value(table, "group")) && "testng".equals(value(table, "name")));
  }

  private static void addReference(Toml.KeyValue libraryOrPlugin, Set<String> references) {
    if (libraryOrPlugin.getValue() instanceof Toml.Table) {
      String reference = value((Toml.Table) libraryOrPlugin.getValue(), REFERENCE);
      if (reference != null) {
        references.add(reference);
      }
    }
  }

  /** A library that shares its version with something else gets a version of its own. */
  private Toml.KeyValue upgradeLibrary(
      Toml.KeyValue library, Set<String> others, Set<String> older) {
    String coordinates = text(library.getValue());
    if (coordinates != null) {
      return UpgradeTestNG.isOlder(coordinates.substring(MODULE.length() + 1), version)
          ? library.withValue(literal(library.getValue(), MODULE + ":" + version))
          : library;
    }
    Toml.Table table = (Toml.Table) library.getValue();
    String reference = value(table, REFERENCE);
    boolean split = others.contains(reference) && older.contains(reference);
    return library.withValue(
        withEntries(
            table,
            entry -> {
              if (split && REFERENCE.equals(name(entry))) {
                Toml.Identifier key = (Toml.Identifier) entry.getKey();
                return entry
                    .withKey(key.withName("version").withSource("version"))
                    .withValue(literal(entry.getValue(), version));
              }
              return "version".equals(name(entry)) ? withVersion(entry) : entry;
            }));
  }

  /** A rich version, such as a strict version, stays as it is. */
  private Toml.KeyValue withVersion(Toml.KeyValue entry) {
    String current = text(entry.getValue());
    return current != null && UpgradeTestNG.isOlder(current, version)
        ? entry.withValue(literal(entry.getValue(), version))
        : entry;
  }

  private static void read(
      Toml.Document document, String tableName, Consumer<Toml.KeyValue> reader) {
    edit(
        document,
        tableName,
        entry -> {
          reader.accept(entry);
          return entry;
        });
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
