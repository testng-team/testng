package org.testng.rewrite;

import org.jspecify.annotations.Nullable;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.AddCommentToImport;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.J;
import org.openrewrite.marker.SearchResult;

/**
 * Adds a comment to the import of a removed type.
 *
 * <p>{@link AddCommentToImport} also changes the import of a whole package in the files that do not
 * use the type. This recipe leaves these files as they are.
 */
public final class CommentRemovedType extends Recipe {

  @Option(
      displayName = "Type name",
      description = "The full name of the removed type.",
      example = "org.testng.ConversionUtils")
  private final String typeName;

  @Option(
      displayName = "Comment",
      description = "What to do.",
      example = "TODO TestNG 8: removed, without a replacement.")
  private final String comment;

  public CommentRemovedType(String typeName, String comment) {
    this.typeName = typeName;
    this.comment = comment;
  }

  public String getTypeName() {
    return typeName;
  }

  public String getComment() {
    return comment;
  }

  @Override
  public String getDisplayName() {
    return "Add a comment to the import of a removed type";
  }

  @Override
  public String getInstanceNameSuffix() {
    return "`" + typeName + "`";
  }

  @Override
  public String getDescription() {
    return "Adds a comment to the import of a type, or of its package when the file uses the type.";
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor() {
    return Preconditions.check(
        Preconditions.or(new UsesType<>(typeName, false), new ImportsType()),
        new AddCommentToImport(comment, typeName).getVisitor());
  }

  /** An import that the code does not use stops the compilation too. */
  private final class ImportsType extends JavaIsoVisitor<ExecutionContext> {
    @Override
    public J.Import visitImport(J.Import anImport, ExecutionContext ctx) {
      return typeName.equals(anImport.getTypeName()) ? SearchResult.found(anImport) : anImport;
    }
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof CommentRemovedType
        && typeName.equals(((CommentRemovedType) o).typeName)
        && comment.equals(((CommentRemovedType) o).comment);
  }

  @Override
  public int hashCode() {
    return typeName.hashCode();
  }
}
