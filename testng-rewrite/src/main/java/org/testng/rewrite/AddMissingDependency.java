package org.testng.rewrite;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.TypeMatcher;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.MethodCall;
import org.openrewrite.java.tree.TypeUtils;

/**
 * Adds a dependency to the projects that use a type and do not have the dependency yet.
 *
 * <p>OpenRewrite scans all the sources before it changes the first one. A recipe that scans them
 * misses a type that another recipe introduces, and sees a type that another recipe removes. With
 * the option {@code afterMigration}, this recipe waits for the second cycle, which {@link
 * UpgradeTestNG} asks for when it changes the version of TestNG.
 */
public final class AddMissingDependency extends ScanningRecipe<ProjectNeeds> {

  @Option(
      displayName = "Group",
      description = "The group of the dependency.",
      example = "org.testng")
  private final String groupId;

  @Option(
      displayName = "Artifact",
      description = "The artifact of the dependency.",
      example = "testng-cli")
  private final String artifactId;

  @Option(
      displayName = "Version",
      description = "The version of the dependency, or a version selector.",
      example = "8.0.0")
  private final String version;

  @Option(
      displayName = "Only if using",
      description = "The pattern of the types that need the dependency.",
      example = "org.testng.cli..*")
  private final String onlyIfUsing;

  @Option(
      displayName = "After the migration",
      description =
          "Looks at the sources after the other recipes have changed them. The default is `false`.",
      required = false)
  private final @Nullable Boolean afterMigration;

  @Option(
      displayName = "Former group",
      description = "Another group of the same artifact. A project that has it stays as it is.",
      example = "com.beust",
      required = false)
  private final @Nullable String formerGroupId;

  @Option(
      displayName = "Only at runtime",
      description =
          "Whether the code that uses the type compiles without the dependency. The default is"
              + " `false`.",
      required = false)
  private final @Nullable Boolean runtimeOnly;

  public AddMissingDependency(
      String groupId,
      String artifactId,
      String version,
      String onlyIfUsing,
      @Nullable Boolean afterMigration,
      @Nullable String formerGroupId,
      @Nullable Boolean runtimeOnly) {
    this.groupId = groupId;
    this.artifactId = artifactId;
    this.version = version;
    this.onlyIfUsing = onlyIfUsing;
    this.afterMigration = afterMigration;
    this.formerGroupId = formerGroupId;
    this.runtimeOnly = runtimeOnly;
  }

  public String getGroupId() {
    return groupId;
  }

  public String getArtifactId() {
    return artifactId;
  }

  public String getVersion() {
    return version;
  }

  public String getOnlyIfUsing() {
    return onlyIfUsing;
  }

  public @Nullable Boolean getAfterMigration() {
    return afterMigration;
  }

  public @Nullable String getFormerGroupId() {
    return formerGroupId;
  }

  public @Nullable Boolean getRuntimeOnly() {
    return runtimeOnly;
  }

  @Override
  public String getDisplayName() {
    return "Add a dependency that the sources use";
  }

  @Override
  public String getInstanceNameSuffix() {
    return "`" + groupId + ":" + artifactId + ":" + version + "`";
  }

  @Override
  public String getDescription() {
    return "Adds a Maven or Gradle dependency to the projects that use a type and do not have the"
        + " dependency yet.";
  }

  @Override
  public ProjectNeeds getInitialValue(ExecutionContext ctx) {
    return new ProjectNeeds();
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getScanner(ProjectNeeds needs) {
    ProjectNeeds.Artifact artifact =
        new ProjectNeeds.Artifact(
            groupId, artifactId, version, Boolean.TRUE.equals(runtimeOnly), formerGroupId);
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        if (tree instanceof SourceFile) {
          needs.scan((SourceFile) tree, ctx);
        }
        if (tree instanceof JavaSourceFile
            && (ctx.getCycle() > 1 || !Boolean.TRUE.equals(afterMigration))) {
          JavaSourceFile source = (JavaSourceFile) tree;
          // Most of the files do not use the type, and the second look costs more.
          if (uses(source, ctx)) {
            source = withoutStaleInterfaces(source, ctx);
            if (uses(source, ctx)) {
              needs.add((SourceFile) tree, artifact, typesIn(source));
            }
          }
        }
        return tree;
      }
    };
  }

  private boolean uses(JavaSourceFile file, ExecutionContext ctx) {
    return !typesIn(file).isEmpty()
        || Visitors.matches(new UsesType<>(onlyIfUsing, true), file, ctx);
  }

  /**
   * A method reference keeps the type of the interface that it had before a recipe changed the call
   * around it. For example, {@code this::run} is still a {@code ThrowingRunnable} of TestNG when
   * AssertJ gets it. This method removes only the types that the parameters of the call contradict.
   */
  private static JavaSourceFile withoutStaleInterfaces(JavaSourceFile file, ExecutionContext ctx) {
    return (JavaSourceFile)
        new JavaIsoVisitor<ExecutionContext>() {
          @Override
          public J.MemberReference visitMemberReference(
              J.MemberReference reference, ExecutionContext context) {
            J.MemberReference visited = super.visitMemberReference(reference, context);
            Cursor enclosing = getCursor().getParentTreeCursor();
            while (enclosing.getValue() instanceof J.Parentheses) {
              enclosing = enclosing.getParentTreeCursor();
            }
            Object parent = enclosing.getValue();
            return parent instanceof MethodCall
                    && isStale(visited.getType(), ((MethodCall) parent).getMethodType())
                ? visited.withType(null)
                : visited;
          }
        }.visitNonNull(file, ctx);
  }

  private static boolean isStale(@Nullable JavaType type, JavaType.@Nullable Method call) {
    JavaType.FullyQualified reference = TypeUtils.asFullyQualified(type);
    // A type variable or an unknown type can stand for the interface.
    return reference != null
        && call != null
        && call.getParameterTypes().stream()
            .map(AddMissingDependency::elementOf)
            .noneMatch(
                parameter ->
                    parameter instanceof JavaType.GenericTypeVariable
                        || parameter instanceof JavaType.Unknown
                        || TypeUtils.isOfClassType(parameter, reference.getFullyQualifiedName()));
  }

  /** A parameter with a variable number of arguments has an array type. */
  private static JavaType elementOf(JavaType type) {
    return type instanceof JavaType.Array ? ((JavaType.Array) type).getElemType() : type;
  }

  /**
   * The names of the top level types that match the pattern in a file. A nested type counts as the
   * top level type that contains it, because an artifact has both or none.
   */
  private Set<String> typesIn(JavaSourceFile file) {
    TypeMatcher pattern = new TypeMatcher(onlyIfUsing);
    return Stream.concat(
            file.getTypesInUse().getTypesInUse().stream(),
            file.getTypesInUse().getUsedMethods().stream().map(JavaType.Method::getDeclaringType))
        .map(TypeUtils::asFullyQualified)
        .filter(Objects::nonNull)
        .map(AddMissingDependency::topLevel)
        .filter(pattern::matches)
        .map(JavaType.FullyQualified::getFullyQualifiedName)
        .collect(Collectors.toSet());
  }

  private static JavaType.FullyQualified topLevel(JavaType.FullyQualified type) {
    JavaType.FullyQualified result = type;
    while (result.getOwningClass() != null) {
      result = result.getOwningClass();
    }
    return result;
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

  @Override
  public boolean equals(@Nullable Object o) {
    if (!(o instanceof AddMissingDependency)) {
      return false;
    }
    AddMissingDependency other = (AddMissingDependency) o;
    return groupId.equals(other.groupId)
        && artifactId.equals(other.artifactId)
        && version.equals(other.version)
        && onlyIfUsing.equals(other.onlyIfUsing)
        && Objects.equals(afterMigration, other.afterMigration)
        && Objects.equals(formerGroupId, other.formerGroupId)
        && Objects.equals(runtimeOnly, other.runtimeOnly);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        groupId, artifactId, version, onlyIfUsing, afterMigration, formerGroupId, runtimeOnly);
  }
}
