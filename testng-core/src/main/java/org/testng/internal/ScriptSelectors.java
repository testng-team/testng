package org.testng.internal;

import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;

/**
 * Creates the method selectors that run a script.
 *
 * <p>The {@code org.testng:testng-script} artifact has the one implementation. This interface
 * connects it to TestNG and is not an extension point: {@link ScriptSelectorFactory} finds the
 * implementation as a service, checks its name and ignores any other one. To select methods with
 * your own code, write an {@link org.testng.IMethodSelector}.
 */
public interface ScriptSelectors {

  /**
   * Returns a method selector that runs {@code expression}. TestNG calls this method only when
   * script selection is on.
   *
   * @param language the language of the {@code <script>} tag
   * @param expression the content of the tag, or {@code null} when it has none
   * @return a predicate that is true for a method that the script includes
   */
  Predicate<ITestNGMethod> create(String language, @Nullable String expression);
}
