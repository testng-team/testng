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
import org.openrewrite.maven.tree.Dependency;
import org.openrewrite.maven.tree.MavenResolutionResult;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.ResolvedGroupArtifactVersion;
import org.openrewrite.maven.tree.Scope;

/**
 * The top level types that the sources of a build declare.
 *
 * <p>A source set sees its own types, and those of the main source set of the projects on its class
 * path. The tests also see the main source set of their project. A Gradle build can give it to
 * another source set as files, which this class does not see: then the project can get a dependency
 * that it does not need. A type that a source set does not see is not enough, because the same type
 * can also come from a library.
 */
final class DeclaredTypes {

  private final Map<JavaProject, Map<String, Set<String>>> types = new HashMap<>();
  private final Map<JavaProject, GradleProject> gradleProjects = new HashMap<>();
  private final Map<String, GradleProject> gradleProjectsByName = new HashMap<>();
  private final Map<JavaProject, MavenResolutionResult> mavenProjects = new HashMap<>();

  void scan(SourceFile file) {
    JavaProject project = file.getMarkers().findFirst(JavaProject.class).orElse(null);
    GradleProject gradle = file.getMarkers().findFirst(GradleProject.class).orElse(null);
    if (gradle != null) {
      // A project without sources has no JavaProject, but it can export the types of another one.
      gradleProjectsByName.put(name(gradle.getGroup(), gradle.getName()), gradle);
      if (project != null) {
        gradleProjects.put(project, gradle);
      }
      return;
    }
    if (project == null) {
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
    if (SourceSets.TEST.equals(sourceSet)) {
      missing.removeAll(in(project, SourceSets.MAIN));
    }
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
    return names.stream()
        .allMatch(
            name ->
                types.keySet().stream()
                    .anyMatch(project -> in(project, SourceSets.MAIN).contains(name)));
  }

  /**
   * The projects of the build on the class path of a source set. After a change of version,
   * OpenRewrite no longer knows what a Gradle project brings, so this also follows the dependencies
   * that each one exports.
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
    Set<String> seen = new HashSet<>();
    List<String> next = new ArrayList<>();
    for (ResolvedDependency dependency : classPath(project, sourceSet)) {
      next.add(name(dependency.getGroupId(), dependency.getArtifactId()));
    }
    while (!next.isEmpty()) {
      String name = next.remove(next.size() - 1);
      if (seen.add(name)) {
        JavaProject other = byName.get(name);
        if (other != null) {
          found.add(other);
        }
        next.addAll(exportedBy(gradleProjectsByName.get(name)));
      }
    }
    return found;
  }

  /** The class path of a Maven project already has all of them. */
  private static List<String> exportedBy(@Nullable GradleProject project) {
    GradleDependencyConfiguration exported =
        project == null ? null : project.getConfiguration("apiElements");
    List<String> names = new ArrayList<>();
    if (exported != null) {
      for (Dependency dependency : exported.getRequested()) {
        names.add(name(dependency.getGroupId(), dependency.getArtifactId()));
      }
    }
    return names;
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

  private static String name(@Nullable String group, @Nullable String artifact) {
    return Objects.toString(group, "") + ":" + artifact;
  }
}
