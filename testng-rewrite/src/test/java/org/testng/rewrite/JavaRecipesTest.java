package org.testng.rewrite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;
import static org.testng.rewrite.Recipes.recipe;
import static org.testng.rewrite.Recipes.sample;
import static org.testng.rewrite.Recipes.testng7;

import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;
import org.openrewrite.test.TypeValidation;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Checks what the recipes do to one Java file. */
public class JavaRecipesTest implements RewriteTest {

  @Override
  public void defaults(RecipeSpec spec) {
    // The class path has TestNG 7, so it has no type for the classes that are new in TestNG 8.
    spec.parser(testng7()).afterTypeValidationOptions(TypeValidation.none());
  }

  @DataProvider
  public Object[][] replacements() {
    return new Object[][] {
      {"MigrateAssertionsToAssertJ", "AssertTest"},
      {"MigrateAssertionsToAssertJ", "StaticAssertTest"},
      {"ReplaceRemovedApis", "CollectionFactories"},
      {"ReplaceRemovedApis", "Launcher"},
      {"MigrateToTestNG8", "RemovedApis"},
    };
  }

  @Test(dataProvider = "replacements")
  public void theRecipeReplacesTheRemovedApis(String recipe, String file) {
    rewriteRun(
        spec -> spec.recipe(recipe(recipe)),
        java(sample("before/" + file + ".java"), sample("after/" + file + ".java")));
  }

  @Test(dataProvider = "replacements")
  public void theRecipeDoesNothingTheSecondTime(String recipe, String file) {
    rewriteRun(
        spec -> spec.recipe(recipe(recipe)).typeValidationOptions(TypeValidation.none()),
        java(sample("after/" + file + ".java")));
  }

  @Test
  public void theRecipeMarksWhatHasNoEquivalent() {
    rewriteRun(
        spec -> spec.recipe(recipe("MigrateToTestNG8")),
        java(
            sample("before/ManualChanges.java"),
            source ->
                source.after(
                    actual -> {
                      assertThat(actual.lines().filter(line -> line.contains("TODO TestNG 8:")))
                          .hasSize(13);
                      return actual;
                    })));
  }

  @DataProvider
  public Object[][] imports() {
    String todo =
        "/* TODO TestNG 8: removed. The default HTML report, org.testng.reporters.jq.Main, replaces it. */\n\n";
    return new Object[][] {
      {"import org.testng.reporters.SuiteHTMLReporter;", "SuiteHTMLReporter", todo},
      {"import org.testng.reporters.SuiteHTMLReporter;", "String", todo},
      {"import org.testng.reporters.*;", "SuiteHTMLReporter", todo},
      {"import org.testng.reporters.*;", "TextReporter", ""},
    };
  }

  @Test(dataProvider = "imports")
  public void theRecipeMarksTheImportOfARemovedType(
      String statement, String usedType, String todo) {
    String before = "package x;\n\n%s" + statement + "\n\nclass A {\n  " + usedType + " a;\n}\n";
    String source = String.format(before, "");
    rewriteRun(
        spec -> spec.recipe(recipe("CommentManualChanges")),
        todo.isEmpty() ? java(source) : java(source, String.format(before, todo)));
  }
}
