package org.testng.rewrite;

import org.openrewrite.ExecutionContext;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaParser;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.search.UsesMethod;
import org.openrewrite.java.tree.J;

/** Replaces {@code TestNG.privateMain}, which TestNG 8 removes, with a command line runner. */
public final class ReplacePrivateMain extends Recipe {

  private static final String RUNNER = "org.testng.cli.jcommander.JCommanderCliRunner";
  private static final MethodMatcher PRIVATE_MAIN =
      new MethodMatcher("org.testng.TestNG privateMain(String[], org.testng.ITestListener)");

  // What the template needs to compile. The class path of the project can be too old to have it.
  private static final String RUNNER_STUB =
      "package org.testng.cli.jcommander; public class JCommanderCliRunner {"
          + " public org.testng.TestNG run(String[] args, org.testng.ITestListener listener) {"
          + " return null; } }";
  private static final String TESTNG_STUB = "package org.testng; public class TestNG {}";
  private static final String LISTENER_STUB =
      "package org.testng; public interface ITestListener {}";

  @Override
  public String getDisplayName() {
    return "Replace `TestNG.privateMain`";
  }

  @Override
  public String getDescription() {
    return "Replaces `TestNG.privateMain(args, listener)` with"
        + " `new JCommanderCliRunner().run(args, listener)`.";
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor() {
    return Preconditions.check(
        Visitors.onlyJava(new UsesMethod<>(PRIVATE_MAIN)),
        new JavaVisitor<ExecutionContext>() {
          @Override
          public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
            J.MethodInvocation call = (J.MethodInvocation) super.visitMethodInvocation(method, ctx);
            if (!PRIVATE_MAIN.matches(call)) {
              return call;
            }
            maybeAddImport(RUNNER);
            maybeRemoveImport("org.testng.TestNG");
            maybeRemoveImport("org.testng.TestNG.privateMain");
            return JavaTemplate.builder(
                    "new JCommanderCliRunner().run(#{any(java.lang.String[])},"
                        + " #{any(org.testng.ITestListener)})")
                .imports(RUNNER)
                .javaParser(
                    JavaParser.fromJavaVersion().dependsOn(TESTNG_STUB, LISTENER_STUB, RUNNER_STUB))
                .build()
                .apply(
                    updateCursor(call),
                    call.getCoordinates().replace(),
                    call.getArguments().toArray());
          }
        });
  }
}
