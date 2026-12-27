package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;

/**
 * Adds {@code testng-asserts} to the projects with a library that calls the TestNG assertions, such
 * as {@code org.reactivestreams:reactive-streams-tck}.
 *
 * <p>These libraries got the assertions from {@code org.testng:testng}. The sources of the project
 * do not show this use, so {@link AddMissingDependency} cannot see it. This recipe reads the
 * classes of the libraries.
 */
public final class AddAssertionsForLibraries extends ScanningRecipe<BuildScripts> {

  @Option(
      displayName = "Version",
      description = "The version of `testng-asserts`.",
      example = "1.0.1")
  private final String version;

  public AddAssertionsForLibraries(String version) {
    this.version = version;
  }

  public String getVersion() {
    return version;
  }

  @Override
  public String getDisplayName() {
    return "Add `testng-asserts` for the libraries that call the TestNG assertions";
  }

  @Override
  public String getDescription() {
    return "Adds `testng-asserts` to the projects with a library that calls the TestNG assertions. It"
        + " reads the classes of the libraries that depend on TestNG.";
  }

  @Override
  public BuildScripts getInitialValue(ExecutionContext ctx) {
    return new BuildScripts();
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getScanner(BuildScripts scripts) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        if (tree instanceof SourceFile) {
          scripts.scan((SourceFile) tree, ctx);
        }
        return tree;
      }
    };
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor(BuildScripts scripts) {
    ProjectNeeds.Artifact asserts =
        new ProjectNeeds.Artifact("org.testng", "testng-asserts", version, true, null);
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        // In the first cycle, the project may not have the dependency for its own sources yet.
        return tree == null || ctx.getCycle() < 2
            ? tree
            : ProjectNeeds.addForLibraries(tree, scripts, asserts, ctx);
      }
    };
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof AddAssertionsForLibraries
        && version.equals(((AddAssertionsForLibraries) o).version);
  }

  @Override
  public int hashCode() {
    return version.hashCode();
  }
}
