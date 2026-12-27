package org.testng.rewrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.openrewrite.SourceFile;
import org.openrewrite.gradle.marker.GradleDependencyConfiguration;
import org.openrewrite.gradle.marker.GradleProject;
import org.openrewrite.java.marker.JavaProject;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.maven.tree.MavenResolutionResult;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.ResolvedGroupArtifactVersion;
import org.openrewrite.maven.tree.Scope;

/**
 * The top level types that the sources of a build declare.
 *
 * <p>A source set sees its own types, those of the main source set of its project, and those of the
 * main source set of the projects on its class path. A type of another project is not enough: the
 * same type can also come from a library.
 */
final class DeclaredTypes {

  private final Map<JavaProject, Map<String, Set<String>>> types = new HashMap<>();
  private final Map<JavaProject, GradleProject> gradleProjects = new HashMap<>();
  private final Map<JavaProject, MavenResolutionResult> mavenProjects = new HashMap<>();

  void scan(SourceFile file) {
    JavaProject project = file.getMarkers().findFirst(JavaProject.class).orElse(null);
    if (project == null) {
      return;
    }
    GradleProject gradle = file.getMarkers().findFirst(GradleProject.class).orElse(null);
    if (gradle != null) {
      gradleProjects.put(project, gradle);
      return;
    }
    file.getMarkers()
        .findFirst(MavenResolutionResult.class)
        .ifPresent(maven -> mavenProjects.put(project, maven));
    if (file instanceof JavaSourceFile) {
      for (J.ClassDeclaration declaration : ((JavaSourceFile) file).getClasses()) {
        if (declaration.getType() != null) {
          types
              .computeIfAbsent(project, p -> new HashMap<>())
              .computeIfAbsent(SourceSets.of(file), s -> new HashSet<>())
              .add(declaration.getType().getFullyQualifiedName());
        }
      }
    }
  }

  /** Whether a source set gets all these types from the sources of the build. */
  boolean containsAll(JavaProject project, String sourceSet, Set<String> names) {
    Set<String> missing = new HashSet<>(names);
    missing.removeAll(in(project, sourceSet));
    missing.removeAll(in(project, SourceSets.MAIN));
    // To read a class path can take a download, so this is only for a type of another project.
    if (missing.isEmpty() || !isInAnyProject(missing)) {
      return missing.isEmpty();
    }
    for (JavaProject other : projectsOnClassPath(project, sourceSet)) {
      missing.removeAll(in(other, SourceSets.MAIN));
    }
    return missing.isEmpty();
  }

  private Set<String> in(JavaProject project, String sourceSet) {
    return types.getOrDefault(project, Map.of()).getOrDefault(sourceSet, Set.of());
  }

  private boolean isInAnyProject(Set<String> names) {
    Set<String> all = new HashSet<>();
    types.keySet().forEach(project -> all.addAll(in(project, SourceSets.MAIN)));
    return all.containsAll(names);
  }

  /**
   * The projects of the build that a source set depends on. After a change of version, OpenRewrite
   * no longer knows what a Gradle project brings, so this also looks at the class path of each.
   */
  private Set<JavaProject> projectsOnClassPath(JavaProject project, String sourceSet) {
    Map<String, JavaProject> byName = new HashMap<>();
    gradleProjects.forEach((p, gradle) -> byName.put(name(gradle.getGroup(), gradle.getName()), p));
    mavenProjects.forEach(
        (p, maven) -> {
          ResolvedGroupArtifactVersion pom = maven.getPom().getGav();
          byName.put(name(pom.getGroupId(), pom.getArtifactId()), p);
        });
    Set<JavaProject> found = new HashSet<>();
    List<ResolvedDependency> next = new ArrayList<>(classPath(project, sourceSet));
    while (!next.isEmpty()) {
      ResolvedDependency dependency = next.remove(next.size() - 1);
      JavaProject other = byName.get(name(dependency.getGroupId(), dependency.getArtifactId()));
      if (other != null && found.add(other)) {
        next.addAll(classPath(other, SourceSets.MAIN));
      }
    }
    return found;
  }

  private List<ResolvedDependency> classPath(JavaProject project, String sourceSet) {
    GradleProject gradle = gradleProjects.get(project);
    if (gradle != null) {
      GradleDependencyConfiguration classPath =
          gradle.getConfiguration(SourceSets.configuration(sourceSet, "compileClasspath"));
      return classPath == null ? List.of() : classPath.getResolved();
    }
    MavenResolutionResult maven = mavenProjects.get(project);
    if (maven == null) {
      return List.of();
    }
    Map<Scope, List<ResolvedDependency>> scopes = maven.getDependencies();
    if (!SourceSets.MAIN.equals(sourceSet)) {
      return scopes.getOrDefault(Scope.Test, List.of());
    }
    List<ResolvedDependency> classPath =
        new ArrayList<>(scopes.getOrDefault(Scope.Compile, List.of()));
    classPath.addAll(scopes.getOrDefault(Scope.Provided, List.of()));
    return classPath;
  }

  private static String name(@Nullable String group, String artifact) {
    return Objects.toString(group, "") + ":" + artifact;
  }
}
