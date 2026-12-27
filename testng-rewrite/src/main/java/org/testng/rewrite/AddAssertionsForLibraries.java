package org.testng.rewrite;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Recipe;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.maven.tree.ResolvedDependency;

/**
 * Adds {@code testng-asserts} to the projects that run a compatibility kit (TCK), such as {@code
 * org.reactivestreams:reactive-streams-tck}.
 *
 * <p>The published kits call the TestNG assertions, and got them from {@code org.testng:testng}.
 * The sources of the project do not show this use, so {@link AddMissingDependency} cannot see it.
 */
public final class AddAssertionsForLibraries extends Recipe {

  private static final Pattern KIT = Pattern.compile("(.*-)?tck(-.*)?");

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
    return "Adds `testng-asserts` to the projects that run a compatibility kit (TCK) with TestNG."
        + " The published kits call the TestNG assertions.";
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor() {
    ProjectNeeds.Artifact asserts =
        new ProjectNeeds.Artifact("org.testng", "testng-asserts", version, true, null);
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        // In the first cycle, the project may not have the dependency for its own sources yet.
        return tree == null || ctx.getCycle() < 2
            ? tree
            : ProjectNeeds.addForLibrary(tree, asserts, AddAssertionsForLibraries::isKit, ctx);
      }
    };
  }

  private static boolean isKit(ResolvedDependency dependency) {
    return KIT.matcher(dependency.getArtifactId()).matches();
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
