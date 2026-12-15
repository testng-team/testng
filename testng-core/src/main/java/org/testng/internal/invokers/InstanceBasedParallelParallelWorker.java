package org.testng.internal.invokers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.testng.IMethodInstance;
import org.testng.ITestNGMethod;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;
import org.testng.internal.IInstanceIdentity;
import org.testng.internal.MethodHelper;
import org.testng.thread.IWorker;

/**
 * The worker factory for {@code parallel="instances"} with {@code group-by-instances}. It makes one
 * worker for each test instance, for the methods of that instance in the list. Each worker gets the
 * parameters of the {@code <test>}, not those of the {@code <class>}. So the before-class and
 * after-class methods do not get the {@code <class>} parameters (GITHUB-3736).
 */
class InstanceBasedParallelParallelWorker extends AbstractParallelWorker {
  @Override
  public List<IWorker<ITestNGMethod>> createWorkers(Arguments arguments) {
    ListMultiMap<Object, ITestNGMethod> lmm = Maps.newSortedListMultiMap();
    for (ITestNGMethod m : arguments.getMethods()) {
      // Group by the instance id, not by the instance. So a lazy @Factory instance is not created
      // only to sort the methods into workers.
      lmm.put(IInstanceIdentity.getInstanceId(m), m);
    }
    List<IWorker<ITestNGMethod>> result = new ArrayList<>();
    IInvoker invoker = arguments.getInvoker();
    ITestInvoker testInvoker = invoker.getTestInvoker();
    IConfigInvoker configInvoker = invoker.getConfigInvoker();
    for (Map.Entry<Object, List<ITestNGMethod>> es : lmm.entrySet()) {
      List<IMethodInstance> methodInstances = MethodHelper.methodsToMethodInstances(es.getValue());
      // The methods of one instance belong to one class. As in ClassBasedParallelWorker, the first
      // method gives the parameters of its <class> tag to the class configuration methods.
      Map<String, String> parameters =
          TestNgMethodUtils.findClassParameters(
              es.getValue().get(0), arguments.getTestContext().getCurrentXmlTest());
      TestMethodWorker tmw =
          new TestMethodWorker(
              testInvoker,
              configInvoker,
              methodInstances,
              parameters,
              arguments.getConfigMethods(),
              arguments.getClassMethodMap(),
              arguments.getTestContext(),
              arguments.getListeners());
      result.add(tmw);
    }

    return result;
  }
}
