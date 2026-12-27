package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.search.UsesMethod;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.JavaSourceFile;

/**
 * Adds {@code testng-yaml} to the projects that have a YAML suite file, and {@code testng-script}
 * to the projects that select methods with a script, in a suite file or in the code.
 */
public final class AddSuiteDependencies extends ScanningRecipe<ProjectNeeds> {

  @Option(
      displayName = "Version",
      description = "The version of the TestNG artifacts.",
      example = "8.0.0")
  private final String version;

  public AddSuiteDependencies(String version) {
    this.version = version;
  }

  public String getVersion() {
    return version;
  }

  @Override
  public String getDisplayName() {
    return "Add the TestNG artifacts that the suites need";
  }

  @Override
  public String getDescription() {
    return "Adds `testng-yaml` for a YAML suite file, and `testng-script` for a suite that selects"
        + " methods with a script.";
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
          needs.scan(file, ctx);
          if (SuiteFiles.isYamlSuite(file)) {
            needs.add(file, artifact("testng-yaml"));
          }
          if (SuiteFiles.hasScript(file) || selectsWithScript(file, ctx)) {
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

  /** Whether the code builds a script, or turns on the scripts of the suites that it runs. */
  private static boolean selectsWithScript(SourceFile file, ExecutionContext ctx) {
    return file instanceof JavaSourceFile
        && (Visitors.matches(new UsesType<>("org.testng.xml.XmlScript", true), file, ctx)
            || Visitors.matches(
                new UsesMethod<>("org.testng.TestNG setScriptSelectionEnabled(boolean)", true),
                file,
                ctx));
  }

  private ProjectNeeds.Artifact artifact(String artifactId) {
    return new ProjectNeeds.Artifact("org.testng", artifactId, version, true, null);
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof AddSuiteDependencies && version.equals(((AddSuiteDependencies) o).version);
  }

  @Override
  public int hashCode() {
    return version.hashCode();
  }
}
