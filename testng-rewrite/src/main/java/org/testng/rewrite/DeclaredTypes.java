package org.testng.rewrite;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.gradle.marker.GradleDependencyConfiguration;
import org.openrewrite.gradle.marker.GradleProject;
import org.openrewrite.java.marker.JavaProject;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.maven.tree.MavenResolutionResult;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.ResolvedGroupArtifactVersion;
import org.openrewrite.maven.tree.ResolvedPom;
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

  private static final String GRADLE_PROJECTS = DeclaredTypes.class.getName() + ".gradleProjects";

  private final Map<JavaProject, Map<String, Set<String>>> types = new HashMap<>();
  private final Map<JavaProject, GradleProject> gradleProjects = new HashMap<>();
  private final Map<JavaProject, MavenResolutionResult> mavenProjects = new HashMap<>();

  void scan(SourceFile file, ExecutionContext ctx) {
    JavaProject project = file.getMarkers().findFirst(JavaProject.class).orElse(null);
    if (project == null) {
      return;
    }
    GradleProject gradle = file.getMarkers().findFirst(GradleProject.class).orElse(null);
    if (gradle != null) {
      gradleProjects.put(project, beforeTheMigration(project, gradle, ctx));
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

  /**
   * The Gradle project as it was in the first cycle, with the class paths that Gradle resolved.
   * When a recipe changes a version, OpenRewrite resolves them again, without the dependencies of
   * the projects of the build. The migration does not change which projects are on a class path.
   */
  private static GradleProject beforeTheMigration(
      JavaProject project, GradleProject gradle, ExecutionContext ctx) {
    Map<JavaProject, GradleProject> projects =
        ctx.computeMessageIfAbsent(GRADLE_PROJECTS, key -> new ConcurrentHashMap<>());
    GradleProject first = projects.putIfAbsent(project, gradle);
    return first == null ? gradle : first;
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

  /** The projects of the build on the class path of a source set. */
  private Set<JavaProject> projectsOnClassPath(JavaProject project, String sourceSet) {
    Map<String, JavaProject> byName = new HashMap<>();
    gradleProjects.forEach((p, gradle) -> byName.put(name(gradle.getGroup(), gradle.getName()), p));
    mavenProjects.forEach((p, maven) -> byName.put(name(maven), p));
    return classPath(project, sourceSet).stream()
        .map(byName::get)
        .filter(Objects::nonNull)
        .collect(Collectors.toSet());
  }

  /** The names of the artifacts on the class path that compiles a source set. */
  private Set<String> classPath(JavaProject project, String sourceSet) {
    GradleProject gradle = gradleProjects.get(project);
    if (gradle != null) {
      GradleDependencyConfiguration classPath =
          gradle.getConfiguration(SourceSets.configuration(sourceSet, "compileClasspath"));
      return classPath == null ? Set.of() : names(classPath.getResolved());
    }
    MavenResolutionResult maven = mavenProjects.get(project);
    if (maven == null) {
      return Set.of();
    }
    Map<Scope, List<ResolvedDependency>> scopes = maven.getDependencies();
    if (!SourceSets.MAIN.equals(sourceSet)) {
      return names(scopes.getOrDefault(Scope.Test, List.of()));
    }
    // For OpenRewrite, these two scopes also have the dependencies of the scope runtime.
    Map<String, ResolvedPom> poms = new HashMap<>();
    mavenProjects.values().forEach(module -> poms.put(name(module), module.getPom()));
    Set<String> classPath = new HashSet<>();
    for (Scope scope : List.of(Scope.Compile, Scope.Provided)) {
      for (ResolvedDependency dependency : scopes.getOrDefault(scope, List.of())) {
        if (dependency.isDirect() && !MavenScopes.isRuntime(maven.getPom(), dependency)) {
          // What a provided dependency needs at runtime is provided too.
          boolean provided = "provided".equals(dependency.getRequested().getScope());
          addCompiled(dependency, provided, poms, classPath);
        }
      }
    }
    return classPath;
  }

  /** Adds a dependency and what it brings to the class path that compiles the main code. */
  private static void addCompiled(
      ResolvedDependency dependency,
      boolean provided,
      Map<String, ResolvedPom> poms,
      Set<String> classPath) {
    if (classPath.add(name(dependency))) {
      ResolvedPom pom = poms.get(name(dependency));
      for (ResolvedDependency child : dependency.getDependencies()) {
        if (provided || !MavenScopes.isRuntime(pom, child)) {
          addCompiled(child, provided, poms, classPath);
        }
      }
    }
  }

  private static Set<String> names(List<ResolvedDependency> dependencies) {
    return dependencies.stream().map(DeclaredTypes::name).collect(Collectors.toSet());
  }

  private static String name(MavenResolutionResult maven) {
    ResolvedGroupArtifactVersion pom = maven.getPom().getGav();
    return name(pom.getGroupId(), pom.getArtifactId());
  }

  private static String name(ResolvedDependency dependency) {
    return name(dependency.getGroupId(), dependency.getArtifactId());
  }

  private static String name(@Nullable String group, @Nullable String artifact) {
    return Objects.toString(group, "") + ":" + artifact;
  }
}
