package com.example.engine;

import java.io.Reader;
import java.util.Map;
import javax.script.AbstractScriptEngine;
import javax.script.Bindings;
import javax.script.ScriptContext;
import javax.script.ScriptEngineFactory;
import javax.script.SimpleBindings;

/** The script is the name of a group. The result is false for a method of that group. */
public class GroupEngine extends AbstractScriptEngine {

  private final ScriptEngineFactory factory;

  GroupEngine(ScriptEngineFactory factory) {
    this.factory = factory;
  }

  @Override
  public Object eval(String script, ScriptContext context) {
    System.out.println("SCRIPT IN " + GroupEngine.class.getModule().getName());
    return !((Map<?, ?>) context.getAttribute("groups")).containsKey(script);
  }

  @Override
  public Object eval(Reader reader, ScriptContext context) {
    throw new UnsupportedOperationException();
  }

  @Override
  public Bindings createBindings() {
    return new SimpleBindings();
  }

  @Override
  public ScriptEngineFactory getFactory() {
    return factory;
  }
}
