package org.testng.internal;

import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.function.Predicate;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;
import org.testng.xml.XmlScript;

/**
 * Creates the method selector for a {@code <script>} tag, when script selection is on. The code
 * that runs the script is in the optional {@code org.testng:testng-script} artifact.
 */
public final class ScriptSelectorFactory {

  private static final String IMPLEMENTATION = "org.testng.script.internal.ScriptEngineSelectors";

  private ScriptSelectorFactory() {}

  /**
   * Returns a method selector that runs the expression of {@code script}. The script selection
   * setting comes from {@link RuntimeBehavior#isScriptSelectionEnabled()}.
   *
   * @param script the {@code <script>} tag
   * @return the selector
   * @see #getScriptSelector(XmlScript, boolean)
   */
  public static Predicate<ITestNGMethod> getScriptSelector(XmlScript script) {
    return getScriptSelector(script, RuntimeBehavior.isScriptSelectionEnabled());
  }

  /**
   * Same as {@link #getScriptSelector(XmlScript)}, but the caller gives the script selection
   * setting. The system property does not count.
   *
   * @param script the {@code <script>} tag
   * @param enabled whether script selection is on
   * @return the selector
   * @throws IllegalArgumentException when {@code enabled} is true and {@code script} or its
   *     language is {@code null}
   * @throws TestNGException when {@code enabled} is false, when {@code testng-script} is missing,
   *     or when no script engine is found for the language
   * @throws NullPointerException when {@code enabled} is true, an engine is found for the language,
   *     and the script has no expression
   */
  public static Predicate<ITestNGMethod> getScriptSelector(XmlScript script, boolean enabled) {
    checkEnabled(enabled);
    String language = script == null ? null : script.getLanguage();
    if (language == null) {
      throw new IllegalArgumentException("Language name must not be null");
    }
    try {
      return implementation(language).create(language, script.getExpression());
    } catch (LinkageError e) {
      // The JVM links the classes of javax.script only when the implementation uses them.
      throw new TestNGException(
          "Cannot run a "
              + language
              + " script. Use the same version of org.testng:testng-script and org.testng:testng."
              + " The Java runtime also needs the java.scripting module.",
          e);
    }
  }

  /**
   * Throws when script selection is off. The message tells how to turn it on.
   *
   * @param enabled whether script selection is on
   * @throws TestNGException when {@code enabled} is false
   */
  public static void checkEnabled(boolean enabled) {
    if (!enabled) {
      throw new TestNGException(
          "Script-based method selection is disabled. Set the "
              + RuntimeBehavior.SCRIPT_SELECTION_ENABLED
              + " system property to true or call TestNG.setScriptSelectionEnabled(true).");
    }
  }

  /**
   * Finds the implementation of {@code testng-script}. The class loader of TestNG must see it. The
   * context class loader does not count, so that the implementation always uses the classes of this
   * TestNG.
   */
  private static ScriptSelectors implementation(String language) {
    ServiceLoader<ScriptSelectors> services =
        ServiceLoader.load(ScriptSelectors.class, ScriptSelectorFactory.class.getClassLoader());
    try {
      return services.stream()
          .filter(provider -> IMPLEMENTATION.equals(provider.type().getName()))
          .findFirst()
          .map(ServiceLoader.Provider::get)
          .orElseThrow(
              () ->
                  new TestNGException(
                      "The suite selects methods with a "
                          + language
                          + " script, but org.testng:testng-script is missing. Add this artifact, in"
                          + " the version of TestNG, and a script engine for "
                          + language
                          + " next to org.testng:testng."));
    } catch (ServiceConfigurationError e) {
      // A class loader can also find the artifact next to another copy of TestNG.
      throw new TestNGException(
          "Cannot use org.testng:testng-script. Use the same version of org.testng:testng-script and"
              + " org.testng:testng, and load both with the same class loader.",
          e);
    }
  }
}
