package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;

/**
 * Adds {@code testng-yaml} to the projects that have a YAML suite file, and {@code testng-script}
 * to the projects that have a suite file with a script.
 */
public final class AddSuiteFileDependencies extends ScanningRecipe<ProjectNeeds> {

  @Option(
      displayName = "Version",
      description = "The version of the TestNG artifacts.",
      example = "8.0.0")
  private final String version;

  public AddSuiteFileDependencies(String version) {
    this.version = version;
  }

  public String getVersion() {
    return version;
  }

  @Override
  public String getDisplayName() {
    return "Add the TestNG artifacts that the suite files need";
  }

  @Override
  public String getDescription() {
    return "Adds `testng-yaml` for a YAML suite file, and `testng-script` for a suite file that"
        + " selects methods with a script.";
  }

  @Override
  public ProjectNeeds getInitialValue(ExecutionContext ctx) {
    return new ProjectNeeds();
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getScanner(ProjectNeeds needs) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        if (tree instanceof SourceFile) {
          SourceFile file = (SourceFile) tree;
          if (SuiteFiles.isYamlSuite(file)) {
            needs.add(file, artifact("testng-yaml"));
          }
          if (SuiteFiles.hasScript(file)) {
            needs.add(file, artifact("testng-script"));
          }
        }
        return tree;
      }
    };
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor(ProjectNeeds needs) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        return tree == null ? null : needs.addTo(tree, ctx);
      }
    };
  }

  private ProjectNeeds.Artifact artifact(String artifactId) {
    return new ProjectNeeds.Artifact("org.testng", artifactId, version, true, null);
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof AddSuiteFileDependencies
        && version.equals(((AddSuiteFileDependencies) o).version);
  }

  @Override
  public int hashCode() {
    return version.hashCode();
  }
}
