package org.testng.rewrite;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.gradle.IsBuildGradle;
import org.openrewrite.gradle.marker.GradleDependencyConfiguration;
import org.openrewrite.gradle.marker.GradleProject;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.marker.JavaProject;
import org.openrewrite.java.marker.JavaSourceSet;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.kotlin.tree.K;
import org.openrewrite.maven.tree.MavenResolutionResult;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.Scope;

/** The artifacts that each project needs, and the source sets that need them. */
public final class ProjectNeeds {

  private static final String MAIN = "main";
  private static final String TEST = "test";
  private static final String TESTNG_GROUP = "org.testng";

  private final Map<JavaProject, Map<Artifact, Set<String>>> sourceSets = new HashMap<>();

  ProjectNeeds() {}

  /** Records that a file needs an artifact. A file outside of a source set is for the tests. */
  void add(SourceFile file, Artifact artifact) {
    String sourceSet =
        file.getMarkers().findFirst(JavaSourceSet.class).map(JavaSourceSet::getName).orElse(TEST);
    file.getMarkers()
        .findFirst(JavaProject.class)
        .ifPresent(
            project ->
                sourceSets
                    .computeIfAbsent(project, p -> new TreeMap<>())
                    .computeIfAbsent(artifact, a -> new TreeSet<>())
                    .add(sourceSet));
  }

  /** Adds the missing artifacts to a build file, and returns any other file as it is. */
  Tree addTo(Tree tree, ExecutionContext ctx) {
    if (!(tree instanceof SourceFile)) {
      return tree;
    }
    JavaProject project = tree.getMarkers().findFirst(JavaProject.class).orElse(null);
    Tree result = tree;
    for (Map.Entry<Artifact, Set<String>> need :
        sourceSets.getOrDefault(project, Map.of()).entrySet()) {
      Set<String> names = need.getValue();
      if (tree.getMarkers().findFirst(MavenResolutionResult.class).isPresent()) {
        result = addToMaven(result, need.getKey(), names.contains(MAIN), ctx);
      } else if (Visitors.matches(new IsBuildGradle<>(), tree, ctx)) {
        for (String name : names) {
          // The configurations of the tests extend those of the main source set.
          if (!TEST.equals(name) || !names.contains(MAIN)) {
            result = addToGradle(result, need.getKey(), name, ctx);
          }
        }
      }
    }
    return result;
  }

  private static Tree addToMaven(Tree pom, Artifact artifact, boolean main, ExecutionContext ctx) {
    MavenResolutionResult maven =
        pom.getMarkers().findFirst(MavenResolutionResult.class).orElseThrow();
    List<ResolvedDependency> dependencies =
        maven.getDependencies().getOrDefault(main ? Scope.Compile : Scope.Test, List.of());
    if (artifact.isIn(dependencies.stream().filter(ResolvedDependency::isDirect))) {
      return pom;
    }
    String scope = main ? (artifact.runtimeOnly ? "runtime" : "compile") : "test";
    return new org.openrewrite.maven.AddDependencyVisitor(
            artifact.groupId,
            artifact.artifactId,
            artifact.version,
            null,
            scope,
            null,
            null,
            null,
            null,
            null,
            null)
        .visitNonNull(pom, ctx);
  }

  private static Tree addToGradle(
      Tree script, Artifact artifact, String sourceSet, ExecutionContext ctx) {
    GradleProject gradle = script.getMarkers().findFirst(GradleProject.class).orElse(null);
    if (gradle == null) {
      return script;
    }
    GradleDependencyConfiguration classpath =
        gradle.getConfiguration(configuration(sourceSet, "runtimeClasspath"));
    if (classpath != null && artifact.isIn(classpath.getDirectResolved().stream())) {
      return script;
    }
    String configuration =
        configuration(sourceSet, artifact.runtimeOnly ? "runtimeOnly" : "implementation");
    Tree result =
        new org.openrewrite.gradle.AddDependencyVisitor(
                artifact.groupId,
                artifact.artifactId,
                artifact.version,
                null,
                configuration,
                null,
                null,
                null,
                ProjectNeeds::isTopLevel,
                null)
            .visitNonNull(script, ctx);
    boolean hasAccessor = MAIN.equals(sourceSet) || TEST.equals(sourceSet);
    return result instanceof K.CompilationUnit && !hasAccessor
        ? quote(result, configuration, ctx)
        : result;
  }

  private static String configuration(String sourceSet, String name) {
    return MAIN.equals(sourceSet)
        ? name
        : sourceSet + Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  /** The dependencies of the project, not those of its build script. */
  private static boolean isTopLevel(Cursor cursor) {
    Cursor parent = cursor.getParentOrThrow();
    return cursor.getValue() instanceof J.Block
        ? parent.getValue() instanceof JavaSourceFile
        : parent.firstEnclosing(J.MethodInvocation.class) == null;
  }

  /**
   * Puts the name of a configuration in quotes. Kotlin has no accessor for the configurations of a
   * source set that the script itself creates, and the quotes also work when there is one.
   */
  private static Tree quote(Tree script, String configuration, ExecutionContext ctx) {
    return new JavaIsoVisitor<ExecutionContext>() {
      @Override
      public J.MethodInvocation visitMethodInvocation(
          J.MethodInvocation method, ExecutionContext p) {
        J.MethodInvocation call = super.visitMethodInvocation(method, p);
        return call.getSelect() == null && call.getSimpleName().equals(configuration)
            ? call.withName(call.getName().withSimpleName('"' + configuration + '"'))
            : call;
      }
    }.visitNonNull(script, ctx);
  }

  /** A dependency to add. */
  static final class Artifact implements Comparable<Artifact> {
    private static final Comparator<Artifact> ORDER =
        Comparator.comparing((Artifact artifact) -> artifact.groupId)
            .thenComparing(artifact -> artifact.artifactId);

    private final String groupId;
    private final String artifactId;
    private final String version;
    private final boolean runtimeOnly;
    private final @Nullable String formerGroupId;

    Artifact(
        String groupId,
        String artifactId,
        String version,
        boolean runtimeOnly,
        @Nullable String formerGroupId) {
      this.groupId = groupId;
      this.artifactId = artifactId;
      this.version = version;
      this.runtimeOnly = runtimeOnly;
      this.formerGroupId = formerGroupId;
    }

    /**
     * Whether a project gets this artifact without a new dependency. What comes through TestNG does
     * not count: TestNG 7 brings AssertJ and JCommander, and TestNG 8 does not.
     */
    private boolean isIn(Stream<ResolvedDependency> dependencies) {
      return dependencies.anyMatch(
          dependency ->
              TESTNG_GROUP.equals(dependency.getGroupId())
                  ? TESTNG_GROUP.equals(groupId) && artifactId.equals(dependency.getArtifactId())
                  : dependency.findDependency(groupId, artifactId) != null
                      || (formerGroupId != null
                          && dependency.findDependency(formerGroupId, artifactId) != null));
    }

    @Override
    public int compareTo(Artifact other) {
      return ORDER.compare(this, other);
    }

    @Override
    public boolean equals(@Nullable Object o) {
      return o instanceof Artifact && compareTo((Artifact) o) == 0;
    }

    @Override
    public int hashCode() {
      return Objects.hash(groupId, artifactId);
    }
  }
}
