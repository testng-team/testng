package org.testng.rewrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.gradle.marker.GradleDependencyConfiguration;
import org.openrewrite.gradle.marker.GradleProject;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.marker.JavaProject;
import org.openrewrite.java.marker.JavaSourceSet;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.kotlin.tree.K;
import org.openrewrite.maven.ChangeDependencyScope;
import org.openrewrite.maven.tree.MavenRepository;
import org.openrewrite.maven.tree.MavenResolutionResult;
import org.openrewrite.maven.tree.ResolvedDependency;
import org.openrewrite.maven.tree.Scope;

/** The artifacts that each project needs, and the source sets that need them. */
public final class ProjectNeeds {

  private static final String MAIN = "main";
  private static final String TEST = "test";
  private static final String TESTNG_GROUP = "org.testng";
  private static final String RUNTIME_CLASSPATH = "runtimeclasspath";

  private final Map<JavaProject, List<Use>> uses = new HashMap<>();
  private final Set<String> declaredTypes = new HashSet<>();
  private final BuildScripts scripts = new BuildScripts();

  ProjectNeeds() {}

  /** Records what a file says about the build: the types that it declares, or the build script. */
  void scan(SourceFile file, ExecutionContext ctx) {
    scripts.scan(file, ctx);
    if (file instanceof JavaSourceFile) {
      for (J.ClassDeclaration declaration : ((JavaSourceFile) file).getClasses()) {
        if (declaration.getType() != null) {
          declaredTypes.add(declaration.getType().getFullyQualifiedName());
        }
      }
    }
  }

  /** Records that a file needs an artifact. A file outside of a source set is for the tests. */
  void add(SourceFile file, Artifact artifact) {
    add(file, artifact, Set.of());
  }

  /**
   * Records that a file needs an artifact for some types. It does not need the artifact when the
   * sources of the build declare all of them: the build of JCommander does not need JCommander.
   *
   * @param types the names of the top level types, or nothing when they are not known
   */
  void add(SourceFile file, Artifact artifact, Set<String> types) {
    String sourceSet =
        file.getMarkers().findFirst(JavaSourceSet.class).map(JavaSourceSet::getName).orElse(TEST);
    file.getMarkers()
        .findFirst(JavaProject.class)
        .ifPresent(
            project ->
                uses.computeIfAbsent(project, p -> new ArrayList<>())
                    .add(new Use(artifact, sourceSet, types)));
  }

  /** The artifacts that a project needs, with the source sets that need them. */
  private Map<Artifact, Set<String>> needsOf(@Nullable JavaProject project) {
    Map<Artifact, Set<String>> sourceSets = new TreeMap<>();
    for (Use use : uses.getOrDefault(project, List.of())) {
      if (use.types.isEmpty() || !declaredTypes.containsAll(use.types)) {
        sourceSets.computeIfAbsent(use.artifact, a -> new TreeSet<>()).add(use.sourceSet);
      }
    }
    return sourceSets;
  }

  /** Adds the missing artifacts to a build file, and returns any other file as it is. */
  Tree addTo(Tree tree, ExecutionContext ctx) {
    if (!(tree instanceof SourceFile)) {
      return tree;
    }
    JavaProject project = tree.getMarkers().findFirst(JavaProject.class).orElse(null);
    Tree result = tree;
    for (Map.Entry<Artifact, Set<String>> need : needsOf(project).entrySet()) {
      Set<String> names = need.getValue();
      if (tree.getMarkers().findFirst(MavenResolutionResult.class).isPresent()) {
        result = addToMaven(result, need.getKey(), names.contains(MAIN), ctx);
      } else if (scripts.isMain((SourceFile) tree)) {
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

  /**
   * Adds the artifact of the TestNG assertions at runtime when a library of the project calls them.
   */
  static Tree addForLibraries(
      Tree tree, BuildScripts scripts, Artifact assertions, ExecutionContext ctx) {
    MavenResolutionResult maven =
        tree.getMarkers().findFirst(MavenResolutionResult.class).orElse(null);
    if (maven != null) {
      List<MavenRepository> repositories = maven.getPom().getRepositories();
      boolean main = needs(in(maven, Scope.Runtime), assertions, repositories, ctx);
      return main || needs(in(maven, Scope.Test), assertions, repositories, ctx)
          ? addToMaven(tree, assertions, main, ctx)
          : tree;
    }
    GradleProject gradle = tree.getMarkers().findFirst(GradleProject.class).orElse(null);
    if (gradle == null || !scripts.isMain((SourceFile) tree)) {
      return tree;
    }
    Set<String> names = new TreeSet<>();
    for (GradleDependencyConfiguration classpath : gradle.getConfigurations()) {
      String name = classpath.getName();
      if (name.toLowerCase(Locale.ROOT).endsWith(RUNTIME_CLASSPATH)
          && needs(classpath.getResolved(), assertions, gradle.getMavenRepositories(), ctx)) {
        String sourceSet = name.substring(0, name.length() - RUNTIME_CLASSPATH.length());
        names.add(sourceSet.isEmpty() ? MAIN : sourceSet);
      }
    }
    Tree result = tree;
    for (String name : names) {
      if (!TEST.equals(name) || !names.contains(MAIN)) {
        result = addToGradle(result, assertions, name, ctx);
      }
    }
    return result;
  }

  /** Whether a class path runs TestNG and a library that calls the assertions, without them. */
  private static boolean needs(
      List<ResolvedDependency> classpath,
      Artifact assertions,
      List<MavenRepository> repositories,
      ExecutionContext ctx) {
    return contains(classpath, "testng")
        && !contains(classpath, assertions.artifactId)
        && classpath.stream()
            .anyMatch(library -> AssertionLibraries.contains(library, repositories, ctx));
  }

  private static boolean contains(List<ResolvedDependency> classpath, String artifactId) {
    return classpath.stream()
        .anyMatch(
            dependency ->
                TESTNG_GROUP.equals(dependency.getGroupId())
                    && artifactId.equals(dependency.getArtifactId()));
  }

  private static Tree addToMaven(Tree pom, Artifact artifact, boolean main, ExecutionContext ctx) {
    MavenResolutionResult maven =
        pom.getMarkers().findFirst(MavenResolutionResult.class).orElseThrow();
    // The tests compile and run with every dependency. The main code compiles with those of the
    // scopes compile and provided.
    List<ResolvedDependency> dependencies = new ArrayList<>();
    if (main) {
      dependencies.addAll(in(maven, artifact.runtimeOnly ? Scope.Runtime : Scope.Compile));
      dependencies.addAll(in(maven, Scope.Provided));
      if (!artifact.runtimeOnly) {
        // For OpenRewrite, the scope compile also has the dependencies of the scope runtime.
        dependencies.removeIf(dependency -> "runtime".equals(dependency.getRequested().getScope()));
      }
    } else {
      dependencies.addAll(in(maven, Scope.Test));
    }
    if (artifact.findIn(direct(dependencies)) != null) {
      return pom;
    }
    String scope = main ? (artifact.runtimeOnly ? "runtime" : "compile") : "test";
    // The scope test has every dependency of the project.
    ResolvedDependency declared = artifact.findIn(direct(in(maven, Scope.Test)));
    if (declared != null) {
      Tree changed =
          new ChangeDependencyScope(
                  declared.getGroupId(),
                  declared.getArtifactId(),
                  "compile".equals(scope) ? null : scope)
              .getVisitor()
              .visitNonNull(pom, ctx);
      if (!isSame(changed, pom)) {
        return changed;
      }
    }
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

  /** A visitor that changes nothing returns the same object. */
  @SuppressWarnings("ReferenceEquality")
  private static boolean isSame(Tree changed, Tree tree) {
    return changed == tree;
  }

  private static List<ResolvedDependency> in(MavenResolutionResult maven, Scope scope) {
    return maven.getDependencies().getOrDefault(scope, List.of());
  }

  private static List<ResolvedDependency> direct(List<ResolvedDependency> dependencies) {
    return dependencies.stream().filter(ResolvedDependency::isDirect).collect(Collectors.toList());
  }

  private static Tree addToGradle(
      Tree script, Artifact artifact, String sourceSet, ExecutionContext ctx) {
    GradleProject gradle = script.getMarkers().findFirst(GradleProject.class).orElse(null);
    if (gradle == null) {
      return script;
    }
    // A project can declare a dependency for only one of the two class paths.
    ResolvedDependency compiled = find(artifact, gradle, sourceSet, "compileClasspath");
    ResolvedDependency run = find(artifact, gradle, sourceSet, "runtimeClasspath");
    boolean compiles = artifact.runtimeOnly || compiled != null;
    if (compiles && run != null) {
      return script;
    }
    if (compiles && !artifact.runtimeOnly && MAIN.equals(sourceSet) && !runsTestNG(gradle)) {
      // The users of the project bring TestNG and this artifact. Only the tests still need it.
      return addToGradle(script, artifact, TEST, ctx);
    }
    // Both class paths get the same version, and the same group when the group has changed.
    ResolvedDependency declared = compiled != null ? compiled : run;
    String configuration = configuration(sourceSet, compiles ? "runtimeOnly" : "implementation");
    Tree result =
        new org.openrewrite.gradle.AddDependencyVisitor(
                declared != null ? declared.getGroupId() : artifact.groupId,
                artifact.artifactId,
                declared != null ? declared.getVersion() : artifact.version,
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

  private static @Nullable ResolvedDependency find(
      Artifact artifact, GradleProject gradle, String sourceSet, String name) {
    GradleDependencyConfiguration classpath =
        gradle.getConfiguration(configuration(sourceSet, name));
    return classpath == null ? null : artifact.findIn(classpath.getDirectResolved());
  }

  private static boolean runsTestNG(GradleProject gradle) {
    GradleDependencyConfiguration classpath =
        gradle.getConfiguration(configuration(MAIN, "runtimeClasspath"));
    return classpath != null && classpath.findResolvedDependency(TESTNG_GROUP, "testng") != null;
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

  /** An artifact that a file needs, and the types that it needs it for. */
  private static final class Use {
    private final Artifact artifact;
    private final String sourceSet;
    private final Set<String> types;

    private Use(Artifact artifact, String sourceSet, Set<String> types) {
      this.artifact = artifact;
      this.sourceSet = sourceSet;
      this.types = types;
    }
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
     * Finds this artifact in the direct dependencies of a project, or below them. What comes
     * through TestNG does not count: TestNG 7 brings AssertJ and JCommander, and TestNG 8 does not.
     */
    private @Nullable ResolvedDependency findIn(List<ResolvedDependency> dependencies) {
      for (ResolvedDependency dependency : dependencies) {
        if (TESTNG_GROUP.equals(dependency.getGroupId())) {
          if (TESTNG_GROUP.equals(groupId) && artifactId.equals(dependency.getArtifactId())) {
            return dependency;
          }
          continue;
        }
        ResolvedDependency found = dependency.findDependency(groupId, artifactId);
        if (found == null && formerGroupId != null) {
          found = dependency.findDependency(formerGroupId, artifactId);
        }
        if (found != null) {
          return found;
        }
      }
      return null;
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
