package org.testng.rewrite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.testng.rewrite.Recipes.recipe;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.openrewrite.config.OptionDescriptor;
import org.openrewrite.config.RecipeDescriptor;
import org.openrewrite.java.JavaParser;
import org.openrewrite.java.MethodMatcher;
import org.openrewrite.java.RemoveMethodInvocations;
import org.openrewrite.java.TypeMatcher;
import org.openrewrite.java.tree.Flag;
import org.openrewrite.java.tree.J;
import org.openrewrite.java.tree.JavaType;
import org.openrewrite.java.tree.TypeUtils;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * Compares the classes of TestNG 7 with those of this build. The migration has to replace or to
 * mark each public type and method that is no longer there.
 */
public class RemovedApiTest {

  /**
   * The patterns of these methods match the type of the arguments in a call, not the type variable
   * in the declaration. The sample files {@code CollectionFactories} and {@code ManualChanges} have
   * such calls.
   */
  private static final Set<String> GENERIC_ARRAYS =
      Set.of("newArrayList(T[]) java.util.List", "newArrayList(T[][]) java.util.List");

  private Map<String, JavaType.FullyQualified> before = Map.of();
  private Map<String, JavaType.FullyQualified> after = Map.of();
  private final Map<String, String> movedTypes = new HashMap<>();
  private final List<TypeMatcher> types = new ArrayList<>();
  private final List<MethodMatcher> methods = new ArrayList<>();

  @BeforeClass
  public void readTheTypesAndTheRecipes() throws IOException {
    List<Path> testng7 =
        Arrays.stream(System.getProperty("testng.rewrite.testng7").split(File.pathSeparator))
            .map(Path::of)
            .toList();
    before =
        types(testng7.stream().filter(jar -> name(jar).startsWith("testng-7")).toList(), testng7);
    try (Stream<Path> files = Files.walk(Path.of(System.getProperty("testng.rewrite.testng8")))) {
      List<Path> testng8 = files.filter(file -> name(file).endsWith(".jar")).toList();
      List<Path> classpath = Stream.concat(testng8.stream(), testng7.stream()).toList();
      after = types(testng8, classpath);
    }
    readOptions(recipe("MigrateToTestNG8").getDescriptor());
  }

  @Test
  public void theMigrationHandlesEachRemovedApi() {
    assertThat(before).hasSizeGreaterThan(200);
    List<String> forgotten = new ArrayList<>();
    before.forEach(
        (name, type) -> {
          JavaType.FullyQualified current = after.get(erase(type));
          if (current == null && types.stream().anyMatch(types -> types.matches(type))) {
            return;
          }
          if (current == null) {
            forgotten.add(name);
          }
          for (JavaType.Variable constant : type.getMembers()) {
            if (constant.hasFlags(Flag.Public)
                && (current == null
                    || current.getMembers().stream()
                        .noneMatch(member -> member.getName().equals(constant.getName())))) {
              forgotten.add(name + " " + constant.getName());
            }
          }
          for (JavaType.Method method : type.getMethods()) {
            if (isApi(method)
                && !GENERIC_ARRAYS.contains(signature(method))
                && !isIn(current, signature(method))
                && methods.stream().noneMatch(methods -> methods.matches(method))) {
              forgotten.add(name + " " + signature(method));
            }
          }
        });
    System.err.println(
        "DBG "
            + before.containsKey("org.testng.collections.Sets")
            + after.containsKey("org.testng.collections.Sets")
            + before.size()
            + types.stream()
                .filter(t -> t.matches(before.get("org.testng.collections.Sets")))
                .map(
                    t ->
                        t.toString()
                            + java.util.Arrays.stream(t.getClass().getDeclaredFields())
                                .map(
                                    f -> {
                                      try {
                                        f.setAccessible(true);
                                        return f.getName() + "=" + f.get(t);
                                      } catch (Exception e) {
                                        return "";
                                      }
                                    })
                                .toList())
                .toList());
    assertThat(forgotten).isEmpty();
  }

  private void readOptions(RecipeDescriptor recipe) {
    Map<String, String> options = new TreeMap<>();
    for (OptionDescriptor option : recipe.getOptions()) {
      options.put(option.getName(), String.valueOf(option.getValue()));
    }
    if (options.containsKey("oldFullyQualifiedTypeName")) {
      String old = options.get("oldFullyQualifiedTypeName");
      movedTypes.put(old, options.get("newFullyQualifiedTypeName"));
      types.add(new TypeMatcher(old));
    }
    if (recipe.getName().equals(CommentRemovedType.class.getName())) {
      types.add(new TypeMatcher(options.get("typeName")));
    }
    // The recipes of OpenRewrite have this option too, with a pattern that matches all of TestNG.
    if (recipe.getName().equals(AddMissingDependency.class.getName())) {
      types.add(new TypeMatcher(options.get("onlyIfUsing")));
    }
    // RemoveMethodInvocations and ReplacePrivateMain do not see the method references. The recipe
    // that adds a comment has to cover their methods too.
    if (options.containsKey("methodPattern")
        && !recipe.getName().equals(RemoveMethodInvocations.class.getName())) {
      methods.add(new MethodMatcher(options.getOrDefault("methodPattern", ""), true));
    }
    if (recipe.getName().equals(ReplaceCollectionFactories.class.getName())) {
      methods.addAll(ReplaceCollectionFactories.factories());
    }
    recipe.getRecipeList().forEach(this::readOptions);
  }

  /** The types of some jars, as OpenRewrite sees them in a project with this class path. */
  private static Map<String, JavaType.FullyQualified> types(List<Path> jars, List<Path> classpath)
      throws IOException {
    TreeSet<String> names = new TreeSet<>();
    for (Path jar : jars) {
      try (JarFile file = new JarFile(jar.toFile())) {
        file.stream()
            .map(entry -> entry.getName())
            .filter(entry -> entry.startsWith("org/testng/") && entry.endsWith(".class"))
            .map(entry -> entry.substring(0, entry.length() - 6).replace('/', '.'))
            .filter(name -> !name.endsWith("-info") && !name.matches(".*\\$\\d.*"))
            .forEach(names::add);
      }
    }
    String fields =
        names.stream()
            .map(name -> name.replace('$', '.') + " f" + names.headSet(name).size() + ";")
            .collect(Collectors.joining("\n"));
    J.CompilationUnit source =
        (J.CompilationUnit)
            JavaParser.fromJavaVersion()
                .classpath(classpath)
                .build()
                .parse("class AllTypes {\n" + fields + "\n}")
                .findFirst()
                .orElseThrow();
    Map<String, JavaType.FullyQualified> types = new TreeMap<>();
    for (J statement : source.getClasses().get(0).getBody().getStatements()) {
      JavaType.FullyQualified type =
          TypeUtils.asFullyQualified(((J.VariableDeclarations) statement).getType());
      if (type != null
          && !(type instanceof JavaType.Unknown)
          && (type.hasFlags(Flag.Public) || type.hasFlags(Flag.Protected))) {
        types.put(type.getFullyQualifiedName(), type);
      }
    }
    return types;
  }

  private static boolean isApi(JavaType.Method method) {
    return method.hasFlags(Flag.Public) || method.hasFlags(Flag.Protected);
  }

  private boolean isIn(JavaType.@Nullable FullyQualified type, String signature) {
    return type != null
        && (type.getMethods().stream()
                .anyMatch(method -> isApi(method) && signature(method).equals(signature))
            || isIn(type.getSupertype(), signature)
            || type.getInterfaces().stream().anyMatch(parent -> isIn(parent, signature)));
  }

  /** The name, the parameters and the result, with the new names of the types that moved. */
  private String signature(JavaType.Method method) {
    return method.getName()
        + method.getParameterTypes().stream()
            .map(this::erase)
            .collect(Collectors.joining(", ", "(", ")"))
        + " "
        + erase(method.getReturnType());
  }

  private String erase(JavaType type) {
    if (type instanceof JavaType.Array) {
      return erase(((JavaType.Array) type).getElemType()) + "[]";
    }
    JavaType.FullyQualified qualified = TypeUtils.asFullyQualified(type);
    if (qualified == null) {
      // A type variable has the name T, whatever its bound is.
      return type instanceof JavaType.GenericTypeVariable ? "T" : String.valueOf(type);
    }
    String name = qualified.getFullyQualifiedName();
    String outer = name.split("\\$", 2)[0];
    return movedTypes.getOrDefault(outer, outer) + name.substring(outer.length());
  }

  private static String name(Path file) {
    return file.getFileName().toString();
  }
}
