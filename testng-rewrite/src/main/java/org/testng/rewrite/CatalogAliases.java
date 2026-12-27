package org.testng.rewrite;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The aliases of the Gradle version catalogs of a project, as the build scripts write them.
 *
 * <p>A script calls {@code libs.testng} the alias {@code testng} of {@code libs.versions.toml}. The
 * settings of the project can give another name to the catalog, but not to the alias.
 */
final class CatalogAliases {

  /** What can follow an alias, as in {@code libs.testng.get()}. */
  private static final Pattern PROVIDER = Pattern.compile("(\\.(asProvider|get)\\(\\))+$");

  private final Set<String> testng = new HashSet<>();
  private final Set<String> others = new HashSet<>();

  void add(String alias, boolean isTestNG) {
    (isTestNG ? testng : others).add(alias.replaceAll("[-_]", "."));
  }

  /** An alias that two catalogs give to different libraries is not enough to know the library. */
  boolean isTestNG(String accessor) {
    String name = PROVIDER.matcher(accessor).replaceFirst("");
    int dot = name.indexOf('.');
    String alias = name.substring(dot + 1);
    // Without a dot it is a variable of the script.
    return dot > 0 && testng.contains(alias) && !others.contains(alias);
  }
}
