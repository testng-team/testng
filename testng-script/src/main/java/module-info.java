/**
 * Runs the {@code <script>} method selectors of a suite. TestNG finds it as a service, and it finds
 * the script engine as a service. It exports nothing, because it has no API.
 */
module org.testng.script {
  requires org.testng;
  requires java.scripting;
  requires static org.jspecify;

  uses javax.script.ScriptEngineFactory;

  provides org.testng.internal.ScriptSelectors with
      org.testng.script.internal.ScriptEngineSelectors;
}
