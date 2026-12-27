package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.JavaSourceFile;

/**
 * Upgrades AssertJ to the last version 3 in a build that uses the TestNG assertions.
 *
 * <p>The migrated assertions call methods that an old AssertJ does not have, such as {@code fail()}
 * without a message.
 */
public final class UpgradeAssertJ extends ScanningRecipe<UpgradeAssertJ.Build> {

  private static final String GROUP = "org.assertj";
  private static final String ARTIFACT = "assertj-core";
  private static final String VERSION = "3.x";

  private final org.openrewrite.maven.UpgradeDependencyVersion maven =
      new org.openrewrite.maven.UpgradeDependencyVersion(
          GROUP, ARTIFACT, VERSION, null, null, null);
  private final org.openrewrite.gradle.UpgradeDependencyVersion gradle =
      new org.openrewrite.gradle.UpgradeDependencyVersion(GROUP, ARTIFACT, VERSION, null);

  @Override
  public String getDisplayName() {
    return "Upgrade AssertJ for the TestNG assertions";
  }

  @Override
  public String getDescription() {
    return "Upgrades `assertj-core` to the last version 3 when a source of the build uses the TestNG"
        + " assertions. The migrated assertions do not compile with an old version.";
  }

  @Override
  public Build getInitialValue(ExecutionContext ctx) {
    return new Build(maven.getInitialValue(ctx), gradle.getInitialValue(ctx));
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getScanner(Build build) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        if (tree instanceof JavaSourceFile
            && (Visitors.matches(new UsesType<>("org.testng.Assert", true), tree, ctx)
                || Visitors.matches(new UsesType<>("org.testng.asserts..*", true), tree, ctx))) {
          build.usesTestNGAssertions = true;
        }
        Visitors.apply(maven.getScanner(build.maven), tree, ctx);
        Visitors.apply(gradle.getScanner(build.gradle), tree, ctx);
        return tree;
      }
    };
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor(Build build) {
    if (!build.usesTestNGAssertions) {
      return TreeVisitor.noop();
    }
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        Tree result = Visitors.apply(maven.getVisitor(build.maven), tree, ctx);
        return Visitors.apply(gradle.getVisitor(build.gradle), result, ctx);
      }
    };
  }

  /** What the recipe learns from the sources and the build files. */
  public static final class Build {
    private final org.openrewrite.maven.UpgradeDependencyVersion.Accumulator maven;
    private final org.openrewrite.gradle.UpgradeDependencyVersion.DependencyVersionState gradle;
    private boolean usesTestNGAssertions;

    private Build(
        org.openrewrite.maven.UpgradeDependencyVersion.Accumulator maven,
        org.openrewrite.gradle.UpgradeDependencyVersion.DependencyVersionState gradle) {
      this.maven = maven;
      this.gradle = gradle;
    }
  }
}
