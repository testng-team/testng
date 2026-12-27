package org.testng.rewrite;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.gradle.IsBuildGradle;
import org.openrewrite.gradle.internal.AddDependencyVisitor;
import org.openrewrite.gradle.marker.GradleProject;
import org.openrewrite.internal.ListUtils;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaSourceFile;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.Statement;
import org.openrewrite.java.tree.TextComment;
import org.openrewrite.marker.Markers;
import org.openrewrite.maven.tree.GroupArtifactVersion;

/**
 * Replaces a dependency on TestNG that requires the YAML capability with the artifact {@code
 * testng-yaml}. TestNG 8 does not have this capability, and Gradle does not resolve a dependency
 * that requires a missing one.
 */
final class YamlCapabilityVisitor extends JavaIsoVisitor<ExecutionContext> {

  private static final String CAPABILITY = "org.testng:testng-yaml";
  private static final String FEATURE = "yaml";
  private static final Pattern TESTNG = Pattern.compile("[\"']*org\\.testng:testng([:\"'@].*)?");
  private static final String COMMENT =
      "TODO TestNG 8: the YAML capability is removed. Use the artifact org.testng:testng-yaml.";

  private final String version;
  private final Set<String> aliases;
  private final Set<String> changedConfigurations = new TreeSet<>();

  /** @param aliases the accessors of TestNG in the version catalogs, such as {@code libs.testng} */
  YamlCapabilityVisitor(String version, Set<String> aliases) {
    this.version = version;
    this.aliases = aliases;
  }

  @Override
  public boolean isAcceptable(SourceFile file, ExecutionContext ctx) {
    return file instanceof JavaSourceFile
        && Visitors.matches(new IsBuildGradle<>(), file, ctx)
        && super.isAcceptable(file, ctx);
  }

  @Override
  public @Nullable J postVisit(J tree, ExecutionContext ctx) {
    J result = super.postVisit(tree, ctx);
    if (!(result instanceof JavaSourceFile)) {
      return result;
    }
    // The recipes that run later see that the project has the artifact.
    JavaSourceFile script = (JavaSourceFile) result;
    for (String configuration : changedConfigurations) {
      GradleProject gradle = script.getMarkers().findFirst(GradleProject.class).orElse(null);
      if (gradle != null) {
        script =
            AddDependencyVisitor.addDependency(
                script,
                gradle.getConfiguration(configuration),
                new GroupArtifactVersion("org.testng", "testng-yaml", version),
                null,
                ctx);
      }
    }
    return script;
  }

  @Override
  public J.MethodInvocation visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
    J.MethodInvocation declaration = super.visitMethodInvocation(method, ctx);
    List<Expression> arguments = declaration.getArguments();
    J.Block details = closure(declaration);
    if (details == null) {
      return declaration;
    }
    Statement capabilities =
        details.getStatements().stream()
            .filter(statement -> requiresYaml(statement))
            .findFirst()
            .orElse(null);
    if (capabilities == null) {
      return declaration;
    }
    if (!required(capabilities).contains(CAPABILITY) && !isTestNG(arguments.get(0))) {
      // Another library can have a feature with this name.
      return declaration;
    }
    if (arguments.size() != 2 || required(capabilities).size() != 1) {
      return comment(declaration);
    }
    changedConfigurations.add(declaration.getSimpleName().replace("\"", ""));
    Expression artifact = artifact(arguments.get(0));
    if (details.getStatements().size() == 1) {
      return declaration.withArguments(List.of(artifact));
    }
    J.Block others =
        details.withStatements(
            ListUtils.filter(
                details.getStatements(),
                statement -> !statement.getId().equals(capabilities.getId())));
    return declaration.withArguments(
        List.of(artifact, ((J.Lambda) arguments.get(1)).withBody(others)));
  }

  private J.MethodInvocation comment(J.MethodInvocation declaration) {
    if (declaration.getComments().stream()
        .anyMatch(comment -> comment.printComment(getCursor()).contains(COMMENT))) {
      return declaration;
    }
    // In Groovy, the last call of a closure has its line break in the return around it.
    Object parent = getCursor().getParentTreeCursor().getValue();
    J line = parent instanceof J.Return ? (J) parent : declaration;
    return declaration.withComments(
        ListUtils.concat(
            declaration.getComments(),
            new TextComment(
                true, " " + COMMENT + " ", line.getPrefix().getWhitespace(), Markers.EMPTY)));
  }

  private J.Literal artifact(Expression testng) {
    boolean single =
        testng instanceof J.Literal
            && String.valueOf(((J.Literal) testng).getValueSource()).startsWith("'");
    String quote = single ? "'" : "\"";
    String coordinates = "org.testng:testng-yaml:" + version;
    return new J.Literal(
        Tree.randomId(),
        testng.getPrefix(),
        Markers.EMPTY,
        coordinates,
        quote + coordinates + quote,
        null,
        JavaType.Primitive.String);
  }

  private boolean isTestNG(Expression dependency) {
    String text = dependency.printTrimmed(getCursor());
    return TESTNG.matcher(text).matches() || aliases.contains(text);
  }

  private static boolean requiresYaml(Statement statement) {
    J.MethodInvocation call = call(statement);
    return call != null
        && "capabilities".equals(call.getSimpleName())
        && required(statement).stream()
            .anyMatch(name -> CAPABILITY.equals(name) || FEATURE.equals(name));
  }

  /** The names of the capabilities, or of the features, that a block requires. */
  private static List<String> required(Statement capabilities) {
    List<String> names = new ArrayList<>();
    J.MethodInvocation call = call(capabilities);
    J.Block block = call == null ? null : closure(call);
    if (block != null) {
      for (Statement statement : block.getStatements()) {
        J.MethodInvocation require = call(statement);
        if (require == null) {
          names.add("");
          continue;
        }
        for (Expression argument : require.getArguments()) {
          Object name = argument instanceof J.Literal ? ((J.Literal) argument).getValue() : "";
          names.add(String.valueOf(name));
        }
      }
    }
    return names;
  }

  /** The block in braces that a call ends with. */
  private static J.@Nullable Block closure(J.MethodInvocation call) {
    List<Expression> arguments = call.getArguments();
    Expression last = arguments.isEmpty() ? null : arguments.get(arguments.size() - 1);
    J body = last instanceof J.Lambda ? ((J.Lambda) last).getBody() : null;
    return body instanceof J.Block ? (J.Block) body : null;
  }

  /** The last call of a Groovy closure is its result. */
  private static J.@Nullable MethodInvocation call(Statement statement) {
    J call = statement instanceof J.Return ? ((J.Return) statement).getExpression() : statement;
    return call instanceof J.MethodInvocation ? (J.MethodInvocation) call : null;
  }
}
