package org.testng.rewrite;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.semver.LatestRelease;
import org.openrewrite.toml.tree.Toml;

/**
 * Changes the version of {@code org.testng:testng} in Maven, in Gradle and in Gradle version
 * catalogs.
 *
 * <p>The recipes of OpenRewrite do most of the work. They skip two places: a version catalog, and a
 * Kotlin configuration in quotes, such as {@code "integrationTestImplementation"("...")}.
 *
 * <p>A dependency that requires the YAML capability of TestNG becomes {@code testng-yaml}.
 */
public final class UpgradeTestNG extends ScanningRecipe<UpgradeTestNG.Versions> {

  @Option(displayName = "Version", description = "The new version of TestNG.", example = "8.0.0")
  private final String version;

  private final org.openrewrite.maven.UpgradeDependencyVersion maven;
  private final org.openrewrite.gradle.UpgradeDependencyVersion gradle;

  public UpgradeTestNG(String version) {
    this.version = version;
    this.maven =
        new org.openrewrite.maven.UpgradeDependencyVersion(
            "org.testng", "testng", version, null, null, null);
    this.gradle =
        new org.openrewrite.gradle.UpgradeDependencyVersion("org.testng", "testng", version, null);
  }

  public String getVersion() {
    return version;
  }

  @Override
  public String getDisplayName() {
    return "Change the version of TestNG";
  }

  @Override
  public String getDescription() {
    return "Changes the version of `org.testng:testng` in Maven, in Gradle and in Gradle version"
        + " catalogs. In Gradle, it also replaces the YAML capability with `testng-yaml`.";
  }

  /** {@link AddMissingDependency} looks at the sources in the second cycle. */
  @Override
  public boolean causesAnotherCycle() {
    return true;
  }

  /** A project may already have a later version than the one of the recipe. */
  static boolean isOlder(String current, String version) {
    LatestRelease order = new LatestRelease(null);
    return order.isValid(null, current) && order.compare(null, current, version) < 0;
  }

  @Override
  public Versions getInitialValue(ExecutionContext ctx) {
    return new Versions(maven.getInitialValue(ctx), gradle.getInitialValue(ctx));
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getScanner(Versions versions) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        if (tree instanceof Toml.Document
            && new VersionCatalogVisitor(version).isAcceptable((SourceFile) tree, ctx)) {
          versions.testngAliases.addAll(
              VersionCatalogVisitor.testngAccessors((Toml.Document) tree));
        }
        Visitors.apply(maven.getScanner(versions.maven), tree, ctx);
        Visitors.apply(gradle.getScanner(versions.gradle), tree, ctx);
        return tree;
      }
    };
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor(Versions versions) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        Tree result =
            Visitors.apply(new YamlCapabilityVisitor(version, versions.testngAliases), tree, ctx);
        result = Visitors.apply(maven.getVisitor(versions.maven), result, ctx);
        result = Visitors.apply(gradle.getVisitor(versions.gradle), result, ctx);
        result = Visitors.apply(new VersionCatalogVisitor(version), result, ctx);
        return Visitors.apply(new KotlinCoordinatesVisitor(version), result, ctx);
      }
    };
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof UpgradeTestNG && Objects.equals(version, ((UpgradeTestNG) o).version);
  }

  @Override
  public int hashCode() {
    return Objects.hashCode(version);
  }

  /** What the recipes of OpenRewrite learn from the build files. */
  public static final class Versions {
    private final org.openrewrite.maven.UpgradeDependencyVersion.Accumulator maven;
    private final org.openrewrite.gradle.UpgradeDependencyVersion.DependencyVersionState gradle;
    private final Set<String> testngAliases = new HashSet<>();

    private Versions(
        org.openrewrite.maven.UpgradeDependencyVersion.Accumulator maven,
        org.openrewrite.gradle.UpgradeDependencyVersion.DependencyVersionState gradle) {
      this.maven = maven;
      this.gradle = gradle;
    }
  }
}
