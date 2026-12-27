package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.tree.J;

/** Runs visitors on files that they may not support. */
final class Visitors {

  private Visitors() {}

  /** Returns what the visitor makes of a file, or the file as it is when the visitor skips it. */
  static @Nullable Tree apply(
      TreeVisitor<?, ExecutionContext> visitor, @Nullable Tree tree, ExecutionContext ctx) {
    return tree instanceof SourceFile && visitor.isAcceptable((SourceFile) tree, ctx)
        ? visitor.visit(tree, ctx)
        : tree;
  }

  /** A search visitor marks what it finds, so a match is a file that is another object. */
  @SuppressWarnings("ReferenceEquality")
  static boolean matches(TreeVisitor<?, ExecutionContext> search, Tree tree, ExecutionContext ctx) {
    return apply(search, tree, ctx) != tree;
  }

  /** Limits a search to Java. A template is Java code, which is wrong in Kotlin or Groovy. */
  static TreeVisitor<?, ExecutionContext> onlyJava(TreeVisitor<?, ExecutionContext> search) {
    return new TreeVisitor<Tree, ExecutionContext>() {
      @Override
      public @Nullable Tree visit(@Nullable Tree tree, ExecutionContext ctx) {
        return tree instanceof J.CompilationUnit ? search.visit(tree, ctx) : tree;
      }
    };
  }
}
