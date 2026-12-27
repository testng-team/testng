package x;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Iterator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.testng.IClass;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.TestNG;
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

  Supplier<List<String>> linkedList() {
    return Lists::newLinkedList;
  }

  Supplier<List<String>> arrayList() {
    return Lists::newArrayList;
  }

  BiFunction<String[], ITestListener, TestNG> launcher() {
    return TestNG::privateMain;
  }

  Consumer<String> sourcePath(TestNG testng) {
    return testng::setSourcePath;
  }

  static class OwnLauncher extends TestNG {
    public static TestNG privateMain(String[] arguments, ITestListener listener) {
      return new TestNG();
    }
  }

  abstract static class OwnMethod implements ITestNGMethod {
    @Override
    public IParameterInfo getFactoryMethodParamsInfo() {
      return null;
    }
  }
}
