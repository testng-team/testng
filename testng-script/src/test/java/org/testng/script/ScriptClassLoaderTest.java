package org.testng.script;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collections;
import java.util.Enumeration;
import java.util.ServiceConfigurationError;
import org.assertj.core.api.AbstractThrowableAssert;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.internal.ScriptSelectorFactory;
import org.testng.internal.ScriptSelectors;
import org.testng.script.internal.ScriptEngineSelectors;
import org.testng.xml.XmlScript;

/**
 * GITHUB-3746. TestNG loads this artifact with its own class loader. Each test gives TestNG a class
 * loader of its own, as some launchers do.
 */
public class ScriptClassLoaderTest {

  private static final String SCRIPT_PACKAGE = ScriptEngineSelectors.class.getPackageName() + ".";

  @Test
  public void theContextClassLoaderDoesNotCount() throws Exception {
    assertThatScriptFailsIn(new TestNGClassLoader(false))
        .hasMessageContaining("org.testng:testng-script is missing");
  }

  @Test(description = "The artifact then implements the interface of the other TestNG")
  public void theArtifactOfAnotherCopyOfTestNGIsRejected() throws Exception {
    assertThatScriptFailsIn(new TestNGClassLoader(true))
        .hasMessageContaining("load both with the same class loader")
        .hasCauseInstanceOf(ServiceConfigurationError.class);
  }

  /** The context class loader is the one of this test, which finds the artifact and an engine. */
  private static AbstractThrowableAssert<?, ?> assertThatScriptFailsIn(TestNGClassLoader loader)
      throws Exception {
    try (loader) {
      Class<?> scriptType = loader.loadClass(XmlScript.class.getName());
      Object script = scriptType.getConstructor().newInstance();
      scriptType.getMethod("setLanguage", String.class).invoke(script, "beanshell");
      scriptType.getMethod("setExpression", String.class).invoke(script, "true");
      return assertThatThrownBy(
              () ->
                  loader
                      .loadClass(ScriptSelectorFactory.class.getName())
                      .getMethod("getScriptSelector", scriptType, boolean.class)
                      .invoke(null, script, true))
          .cause();
    }
  }

  /**
   * Loads a second copy of TestNG. The artifact comes from the usual class loader, or is hidden.
   */
  private static class TestNGClassLoader extends URLClassLoader {

    private final boolean seesTheArtifact;

    TestNGClassLoader(boolean seesTheArtifact) {
      super(
          new URL[] {TestNG.class.getProtectionDomain().getCodeSource().getLocation()},
          TestNG.class.getClassLoader());
      this.seesTheArtifact = seesTheArtifact;
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
      return seesTheArtifact || !name.equals("META-INF/services/" + ScriptSelectors.class.getName())
          ? super.getResources(name)
          : Collections.emptyEnumeration();
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (name.startsWith(SCRIPT_PACKAGE)) {
        if (!seesTheArtifact) {
          throw new ClassNotFoundException(name);
        }
      } else if (name.startsWith("org.testng.")) {
        synchronized (getClassLoadingLock(name)) {
          Class<?> loaded = findLoadedClass(name);
          return loaded == null ? findClass(name) : loaded;
        }
      }
      return super.loadClass(name, resolve);
    }
  }
}
