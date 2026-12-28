module com.example.engine {
  requires java.scripting;

  provides javax.script.ScriptEngineFactory with
      com.example.engine.GroupEngineFactory;
}
