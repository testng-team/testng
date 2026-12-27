package org.testng.rewrite;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.openrewrite.Cursor;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Preconditions;
import org.openrewrite.Recipe;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaTemplate;
import org.openrewrite.java.JavaVisitor;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.search.UsesType;
import org.openrewrite.java.tree.Expression;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.TypeTree;
import org.openrewrite.trait.Comments;

/**
 * Replaces the factory methods of {@code org.testng.collections} that TestNG 8 removes with the
 * constructors of the JDK.
 */
public final class ReplaceCollectionFactories extends Recipe {

  /** A factory method, the template that replaces its calls, and the types of the template. */
  private static final class Replacement {
    private final MethodMatcher factory;
    private final String code;
    private final String[] imports;

    private Replacement(MethodMatcher factory, String code, String[] imports) {
      this.factory = factory;
      this.code = code;
      this.imports = imports;
    }
  }

  private static final String ANY = "#{any()}";
  private static final String COLLECTION = "#{any(java.util.Collection)}";

  // The order matters: the variable arity methods also match the calls of the methods before them.
  private static final List<Replacement> REPLACEMENTS =
      List.of(
          replacement("Lists newArrayList()", "new ArrayList<>()", "java.util.ArrayList"),
          replacement(
              "Lists newArrayList(int)", "new ArrayList<>(#{any(int)})", "java.util.ArrayList"),
          replacement(
              "Lists newArrayList(java.util.Collection)",
              "new ArrayList<>(" + COLLECTION + ")",
              "java.util.ArrayList"),
          replacement("Lists newLinkedList()", "new LinkedList<>()", "java.util.LinkedList"),
          replacement(
              "Lists newLinkedList(java.util.Collection)",
              "new LinkedList<>(" + COLLECTION + ")",
              "java.util.LinkedList"),
          replacement(
              "Lists newArrayList(*[])",
              "new ArrayList<>(Arrays.asList(" + ANY + "))",
              "java.util.ArrayList",
              "java.util.Arrays"),
          replacement("Maps newHashMap()", "new HashMap<>()", "java.util.HashMap"),
          replacement(
              "Maps newHashMap(java.util.Map)",
              "new HashMap<>(#{any(java.util.Map)})",
              "java.util.HashMap"),
          replacement("Maps newHashtable()", "new Hashtable<>()", "java.util.Hashtable"),
          replacement(
              "Maps newConcurrentMap()",
              "new ConcurrentHashMap<>()",
              "java.util.concurrent.ConcurrentHashMap"),
          replacement(
              "Maps newLinkedHashMap()", "new LinkedHashMap<>()", "java.util.LinkedHashMap"),
          replacement(
              "Maps synchronizedLinkedHashMap()",
              "Collections.synchronizedMap(new LinkedHashMap<>())",
              "java.util.Collections",
              "java.util.LinkedHashMap"),
          replacement("Sets newHashSet()", "new HashSet<>()", "java.util.HashSet"),
          replacement(
              "Sets newConcurrentHashSet()",
              "ConcurrentHashMap.newKeySet()",
              "java.util.concurrent.ConcurrentHashMap"),
          replacement(
              "Sets newHashSet(java.util.Collection)",
              "new HashSet<>(" + COLLECTION + ")",
              "java.util.HashSet"),
          replacement(
              "Sets newLinkedHashSet()", "new LinkedHashSet<>()", "java.util.LinkedHashSet"),
          replacement(
              "Sets newLinkedHashSet(java.util.Collection)",
              "new LinkedHashSet<>(" + COLLECTION + ")",
              "java.util.LinkedHashSet"),
          replacement(
              "Sets newHashSet(*[])",
              "new HashSet<>(Arrays.asList(" + ANY + "))",
              "java.util.HashSet",
              "java.util.Arrays"));

  /** TestNG 8 still has this one. */
  private static final MethodMatcher STAYS =
      new MethodMatcher("org.testng.collections.Lists newArrayList()");

  private static final String COMMENT =
      " TODO TestNG 8: removed. Use a constructor of the JDK, such as ArrayList::new. ";

  private static Replacement replacement(String factory, String code, String... imports) {
    return new Replacement(new MethodMatcher("org.testng.collections." + factory), code, imports);
  }

  /** The factories that this recipe replaces in the calls and marks in the references. */
  static List<MethodMatcher> factories() {
    return REPLACEMENTS.stream()
        .map(replacement -> replacement.factory)
        .collect(Collectors.toList());
  }

  @Override
  public String getDisplayName() {
    return "Replace the collection factories of TestNG";
  }

  @Override
  public String getDescription() {
    return "Replaces the methods of `org.testng.collections.Lists`, `Maps` and `Sets` that"
        + " TestNG 8 removes with the constructors of the JDK. It adds a comment to the references to"
        + " these methods.";
  }

  @Override
  public TreeVisitor<?, ExecutionContext> getVisitor() {
    return Preconditions.check(
        Visitors.onlyJava(new UsesType<>("org.testng.collections.*", false)), new Visitor());
  }

  private static final class Visitor extends JavaVisitor<ExecutionContext> {
    @Override
    public J visitMethodInvocation(J.MethodInvocation method, ExecutionContext ctx) {
      J.MethodInvocation call = (J.MethodInvocation) super.visitMethodInvocation(method, ctx);
      for (Replacement replacement : REPLACEMENTS) {
        if (replacement.factory.matches(call)) {
          return replace(call, replacement);
        }
      }
      return call;
    }

    /** Only the expected type tells which constructor a reference needs, so this adds a comment. */
    @Override
    public J visitMemberReference(J.MemberReference reference, ExecutionContext ctx) {
      J.MemberReference result = (J.MemberReference) super.visitMemberReference(reference, ctx);
      return !STAYS.matches(result.getMethodType())
              && factories().stream().anyMatch(factory -> factory.matches(result.getMethodType()))
          ? Comments.of(new Cursor(getCursor().getParentOrThrow(), result))
              .multilineComment(COMMENT)
          : result;
    }

    private J replace(J.MethodInvocation call, Replacement replacement) {
      Object[] arguments =
          call.getArguments().stream().filter(a -> !(a instanceof J.Empty)).toArray();
      // A call with several elements needs one placeholder for each of them.
      String code = replacement.code.replace(ANY, placeholders(arguments.length));
      for (String type : replacement.imports) {
        maybeAddImport(type);
      }
      for (String type : List.of("Lists", "Maps", "Sets")) {
        String name = "org.testng.collections." + type;
        maybeRemoveImport(name);
        maybeRemoveImport(name + "." + call.getSimpleName());
      }
      J replaced =
          JavaTemplate.builder(code)
              .imports(replacement.imports)
              .build()
              .apply(updateCursor(call), call.getCoordinates().replace(), arguments);
      if (call.getTypeParameters() == null) {
        return replaced;
      }
      return replaced instanceof J.NewClass
          ? withTypeArguments((J.NewClass) replaced, call.getTypeParameters())
          : ((J.MethodInvocation) replaced)
              .getPadding()
              .withTypeParameters(call.getPadding().getTypeParameters());
    }

    /** {@code Lists.<String>newArrayList()} becomes {@code new ArrayList<String>()}. */
    private static J withTypeArguments(J.NewClass created, List<Expression> arguments) {
      TypeTree type = created.getClazz();
      return type instanceof J.ParameterizedType
          ? created.withClazz(((J.ParameterizedType) type).withTypeParameters(arguments))
          : created;
    }

    private static String placeholders(int count) {
      return String.join(", ", Collections.nCopies(count, ANY));
    }
  }
}
