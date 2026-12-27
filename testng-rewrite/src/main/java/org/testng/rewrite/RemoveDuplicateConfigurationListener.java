package org.testng.rewrite;

import java.util.stream.Collectors;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.TypeTree;
import org.openrewrite.java.tree.TypeUtils;

/**
 * Removes {@code IConfigurationListener2} from the classes that also name {@code
 * IConfigurationListener}. Without this, the change of the type gives them the same interface
 * twice, which does not compile.
 */
public final class RemoveDuplicateConfigurationListener extends Recipe {

  private static final String OLD = "org.testng.IConfigurationListener2";
  private static final String NEW = "org.testng.IConfigurationListener";

  @Override
  public String getDisplayName() {
    return "Remove a duplicate `IConfigurationListener2`";
  }

  @Override
  public String getDescription() {
    return "Removes `IConfigurationListener2` from the classes that also name"
        + " `IConfigurationListener`.";
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor() {
    return Preconditions.check(
        new UsesType<>(OLD, false),
        new JavaIsoVisitor<ExecutionContext>() {
          @Override
          public J.ClassDeclaration visitClassDeclaration(
              J.ClassDeclaration declaration, ExecutionContext ctx) {
            J.ClassDeclaration type = super.visitClassDeclaration(declaration, ctx);
            if (type.getImplements() == null
                || type.getImplements().stream().noneMatch(name -> is(name, NEW))) {
              return type;
            }
            maybeRemoveImport(OLD);
            return type.withImplements(
                type.getImplements().stream()
                    .filter(name -> !is(name, OLD))
                    .collect(Collectors.toList()));
          }
        });
  }

  private static boolean is(TypeTree name, String type) {
    return TypeUtils.isOfClassType(name.getType(), type);
  }
}
