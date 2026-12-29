package org.testng.listeners.samples.issue1195.factory;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.ITestNGListener;
import org.testng.ITestNGListenerFactory;
import org.testng.listeners.issue1195.CountingInterceptor;

/**
 * An interceptor that is also the listener factory of the run. It counts its own calls and the
 * listener creations that the run asks it for.
 */
public class MixedListenerFactory extends CountingInterceptor implements ITestNGListenerFactory {

  private static final AtomicInteger CREATED = new AtomicInteger();

  /** Sets the count of created listeners back to zero. */
  public static void reset() {
    CREATED.set(0);
  }

  /** Returns how many listener creations the run asked for since the last reset. */
  public static int createdListeners() {
    return CREATED.get();
  }

  /** Creates the listener, and counts that the run asked this factory for it. */
  @Override
  public ITestNGListener createListener(Class<? extends ITestNGListener> listenerClass) {
    CREATED.incrementAndGet();
    try {
      return listenerClass.getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }
}
