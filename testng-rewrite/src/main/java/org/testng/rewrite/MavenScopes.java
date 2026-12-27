package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.maven.tree.Dependency;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.ResolvedPom;
import org.openrewrite.maven.tree.Scope;

/** The scopes of the Maven dependencies. */
final class MavenScopes {

  private MavenScopes() {}

  /**
   * Whether a dependency has the scope runtime. OpenRewrite keeps the scope as the POM writes it:
   * it can be a property, or nothing when the dependency management gives it.
   *
   * @param pom the POM that declares the dependency, or null when the build does not contain it
   */
  static boolean isRuntime(@Nullable ResolvedPom pom, ResolvedDependency dependency) {
    Dependency requested = dependency.getRequested();
    String scope = requested.getScope();
    if (pom == null) {
      return "runtime".equals(scope);
    }
    if (scope != null) {
      return "runtime".equals(pom.getValue(scope));
    }
    return pom.getManagedScope(
            dependency.getGroupId(),
            dependency.getArtifactId(),
            requested.getType(),
            requested.getClassifier())
        == Scope.Runtime;
  }
}
