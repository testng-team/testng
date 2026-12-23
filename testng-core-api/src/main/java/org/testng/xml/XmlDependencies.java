package org.testng.xml;

import java.util.HashMap;
import java.util.Map;

public class XmlDependencies {

  private Map<String, String> m_xmlDependencyGroups = new HashMap<>();

  public void onGroup(String name, String dependsOn) {
    m_xmlDependencyGroups.put(name, dependsOn);
  }

  public Map<String, String> getDependencies() {
    return m_xmlDependencyGroups;
  }
}
