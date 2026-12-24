package org.testng.xml;

import java.util.ArrayList;
import java.util.List;

public class XmlRun {

  private List<String> m_excludes = new ArrayList<>();

  public List<String> getExcludes() {
    return m_excludes;
  }

  public void onExclude(String name) {
    m_excludes.add(name);
  }

  private List<String> m_includes = new ArrayList<>();

  public List<String> getIncludes() {
    return m_includes;
  }

  public void onInclude(String name) {
    m_includes.add(name);
  }
}
