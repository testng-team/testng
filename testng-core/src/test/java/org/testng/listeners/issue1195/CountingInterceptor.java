package org.testng.listeners.issue1195;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IMethodInstance;
import org.testng.IMethodInterceptor;
import org.testng.ITestContext;

/** An interceptor that counts its calls. Each subclass counts on its own. */
public abstract class CountingInterceptor implements IMethodInterceptor {

  private static final Map<Class<?>, AtomicInteger> INVOCATIONS = new ConcurrentHashMap<>();

  /** Sets the count of each interceptor back to zero. */
  public static void reset() {
    INVOCATIONS.clear();
  }

  /**
   * Returns how often the run called the interceptor {@code interceptor} since the last {@link
   * #reset()}.
   *
   * @param interceptor the class of the interceptor.
   * @return the number of calls.
   */
  public static int invocations(Class<?> interceptor) {
    AtomicInteger count = INVOCATIONS.get(interceptor);
    return count == null ? 0 : count.get();
  }

  @Override
  public List<IMethodInstance> intercept(List<IMethodInstance> methods, ITestContext context) {
    INVOCATIONS.computeIfAbsent(getClass(), each -> new AtomicInteger()).incrementAndGet();
    return methods;
  }
}
