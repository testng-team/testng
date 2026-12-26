package org.testng.script.internal;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.function.Predicate;
import javax.script.ScriptEngineFactory;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;
import org.testng.internal.ScriptSelectors;

/**
 * Creates the method selector for a {@code <script>} tag. It finds a script engine for the language
 * of the tag through {@link ServiceLoader}.
 *
 * <p>TestNG creates this class by its name, and only when script selection is on. Do not use it
 * directly.
 */
public final class ScriptEngineSelectors implements ScriptSelectors {

  private static final Map<String, ScriptEngineFactory> ENGINE_FACTORIES = new HashMap<>();

  /**
   * Returns a method selector that runs {@code expression}.
   *
   * <p>The case of the language name does not count. This class keeps each engine factory that it
   * finds. When it knows no engine for the language, it loads the engine factories again.
   *
   * @param language the language of the {@code <script>} tag
   * @param expression the content of the tag
   * @return the selector
   * @throws TestNGException when no script engine is found for the language
   * @throws NullPointerException when an engine is found for the language, and {@code expression}
   *     is {@code null}
   */
  @Override
  public Predicate<ITestNGMethod> create(String language, @Nullable String expression) {
    String languageName = language.toLowerCase(Locale.ROOT);
    ScriptEngineFactory engineFactory = ENGINE_FACTORIES.get(languageName);
    if (engineFactory == null) {
      ServiceLoader<ScriptEngineFactory> loader = ServiceLoader.load(ScriptEngineFactory.class);
      for (ScriptEngineFactory factory : loader) {
        ENGINE_FACTORIES.put(factory.getLanguageName().toLowerCase(Locale.ROOT), factory);
      }

      engineFactory = ENGINE_FACTORIES.get(languageName);
    }

    if (engineFactory == null) {
      throw new TestNGException(
          "No engine found for language: "
              + language
              + ". "
              + "Please check your dependencies and have a look at "
              + "https://github.com/cbeust/testng/wiki/Supported-script-engines");
    }

    return new ScriptMethodSelector(
        engineFactory.getScriptEngine(),
        Objects.requireNonNull(expression, "the <script> tag carries no expression"));
  }
}
