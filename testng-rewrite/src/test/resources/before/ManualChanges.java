package x;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;
import org.testng.IClass;
import org.testng.ITestNGMethod;
import org.testng.collections.Lists;
import org.testng.internal.IParameterInfo;
import org.testng.internal.Utils;
import org.testng.internal.reflect.ReflectionRecipes;
import org.testng.reporters.SuiteHTMLReporter;
import org.testng.xml.XmlClass;

class ManualChanges {
  Object[] instances(IClass testClass) {
    return testClass.getInstances(true, "");
  }

  int index(ITestNGMethod method) {
    return method.getFactoryMethodParamsInfo().getIndex();
  }

  List<String> list(Iterator<String> strings) {
    return Lists.newArrayList(strings);
  }

  List<String> list(String[] first, String[] second) {
    return Lists.newArrayList(first, second);
  }

  String xml(XmlClass xmlClass) {
    return xmlClass.toXml("");
  }

  Class<?> reporter() {
    return SuiteHTMLReporter.class;
  }

  void write(String text) {
    Utils.writeFile("target", "report.txt", text);
  }

  Function<Method, Parameter[]> parameters() {
    return ReflectionRecipes::getMethodParameters;
  }

  abstract static class OwnMethod implements ITestNGMethod {
    @Override
    public IParameterInfo getFactoryMethodParamsInfo() {
      return null;
    }
  }
}
