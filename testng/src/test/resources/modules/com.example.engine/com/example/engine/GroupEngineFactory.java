package com.example.engine;

import java.util.List;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineFactory;

/** A script engine in an explicit module, because {@code jlink} refuses an automatic one. */
public class GroupEngineFactory implements ScriptEngineFactory {

  @Override
  public String getEngineName() {
    return "group";
  }

  @Override
  public String getEngineVersion() {
    return "1";
  }

  @Override
  public List<String> getExtensions() {
    return List.of();
  }

  @Override
  public List<String> getMimeTypes() {
    return List.of();
  }

  @Override
  public List<String> getNames() {
    return List.of("group");
  }

  @Override
  public String getLanguageName() {
    return "group";
  }

  @Override
  public String getLanguageVersion() {
    return "1";
  }

  @Override
  public Object getParameter(String key) {
    return null;
  }

  @Override
  public String getMethodCallSyntax(String object, String method, String... arguments) {
    throw new UnsupportedOperationException();
  }

  @Override
  public String getOutputStatement(String text) {
    throw new UnsupportedOperationException();
  }

  @Override
  public String getProgram(String... statements) {
    throw new UnsupportedOperationException();
  }

  @Override
  public ScriptEngine getScriptEngine() {
    return new GroupEngine(this);
  }
}
