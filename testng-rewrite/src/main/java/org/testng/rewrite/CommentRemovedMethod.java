package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.tree.Flag;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.trait.Comments;

/**
 * Adds a comment to the uses of a removed method: its calls, the references to it, and the methods
 * that override it.
 */
public final class CommentRemovedMethod extends Recipe {

  @Option(
      displayName = "Method pattern",
      description = "The pattern of the removed method. It also matches the subclasses.",
      example = "org.testng.IClass addInstance(Object)")
  private final String methodPattern;

  @Option(
      displayName = "Comment",
      description = "What to do.",
      example = "TODO TestNG 8: removed, without a replacement.")
  private final String comment;

  public CommentRemovedMethod(String methodPattern, String comment) {
    this.methodPattern = methodPattern;
    this.comment = comment;
  }

  public String getMethodPattern() {
    return methodPattern;
  }

  public String getComment() {
    return comment;
  }

  @Override
  public String getDisplayName() {
    return "Add a comment to the uses of a removed method";
  }

  @Override
  public String getInstanceNameSuffix() {
    return "`" + methodPattern + "`";
  }

  @Override
  public String getDescription() {
    return "Adds a comment to the calls of a method, to the references to it, and to the methods"
        + " that override it.";
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor() {
    MethodMatcher removed = new MethodMatcher(methodPattern, true);
    MethodMatcher removedStatic = new MethodMatcher(methodPattern, false);
    return new JavaIsoVisitor<>() {
      @Override
      public J.MethodInvocation visitMethodInvocation(
          J.MethodInvocation method, ExecutionContext ctx) {
        J.MethodInvocation call = super.visitMethodInvocation(method, ctx);
        return isRemoved(call.getMethodType()) ? comment(call) : call;
      }

      @Override
      public J.NewClass visitNewClass(J.NewClass newClass, ExecutionContext ctx) {
        J.NewClass call = super.visitNewClass(newClass, ctx);
        return isRemoved(call.getMethodType()) ? comment(call) : call;
      }

      @Override
      public J.MemberReference visitMemberReference(
          J.MemberReference reference, ExecutionContext ctx) {
        J.MemberReference result = super.visitMemberReference(reference, ctx);
        return isRemoved(result.getMethodType()) ? comment(result) : result;
      }

      @Override
      public J.MethodDeclaration visitMethodDeclaration(
          J.MethodDeclaration method, ExecutionContext ctx) {
        J.MethodDeclaration result = super.visitMethodDeclaration(method, ctx);
        JavaType.Method type = result.getMethodType();
        return type != null && !type.isConstructor() && isRemoved(type) ? comment(result) : result;
      }

      // A subclass of TestNG can have a static method of its own with the same signature.
      private boolean isRemoved(JavaType.@Nullable Method type) {
        return type != null && (type.hasFlags(Flag.Static) ? removedStatic : removed).matches(type);
      }

      // The text does not change when the comment is already there.
      private <T extends J> T comment(T tree) {
        return Comments.of(new Cursor(getCursor().getParentOrThrow(), tree))
            .multilineComment(" " + comment + " ");
      }
    };
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof CommentRemovedMethod
        && methodPattern.equals(((CommentRemovedMethod) o).methodPattern)
        && comment.equals(((CommentRemovedMethod) o).comment);
  }

  @Override
  public int hashCode() {
    return methodPattern.hashCode();
  }
}
