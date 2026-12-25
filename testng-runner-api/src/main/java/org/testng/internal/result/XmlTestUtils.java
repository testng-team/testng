package org.testng.internal.result;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlTest;

public final class XmlTestUtils {

  private XmlTestUtils() {}

  public static Map<String, String> findMethodParameters(
      XmlTest test, @Nullable String className, String methodName) {
    Map<String, String> result = test.getAllParameters();
    for (XmlClass xmlClass : test.getXmlClasses()) {
      if (xmlClass.getName().equals(className)) {
        result.putAll(xmlClass.getLocalParameters());
        for (XmlInclude include : xmlClass.getIncludedMethods()) {
          if (include.getName().equals(methodName)) {
            result.putAll(include.getLocalParameters());
            break;
          }
        }
      }
    }

    return result;
  }
}
