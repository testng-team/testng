package test.hook.samples;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IConfigurable;
import org.testng.IConfigureCallBack;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class TimedConfigurableSample {
  public static class Base {
    public final AtomicInteger bodies = new AtomicInteger();
    public final AtomicInteger hooks = new AtomicInteger();
    public final AtomicInteger tests = new AtomicInteger();
    public final CountDownLatch entered = new CountDownLatch(1);
    public boolean externalInterruptPreserved;
    public final CountDownLatch finished = new CountDownLatch(1);
    public final java.util.List<Thread> workers = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeMethod(timeOut = 1000)
    public void setUp(ITestContext context) throws InterruptedException {
      workers.add(Thread.currentThread());
      int attempt = bodies.incrementAndGet();
      entered.countDown();
      String mode = context.getCurrentXmlTest().getParameter("mode");
      try {
        if (attempt == 2 && mode.endsWith("retry")) {
          new CountDownLatch(0).await();
        }
        if ("external-interrupt".equals(mode)
            || "timeout".equals(mode)
            || ("timeout-retry".equals(mode) && attempt == 1)) {
          new CountDownLatch(1).await(3, TimeUnit.SECONDS);
        } else if ("caused-failure".equals(mode)) {
          throw new IllegalStateException(
              "configuration failed", new IllegalArgumentException("original cause"));
        } else if ("failure".equals(mode) || ("retry".equals(mode) && attempt == 1)) {
          throw new IllegalStateException("configuration failed");
        }
      } finally {
        finished.countDown();
      }
    }

    @Test
    public void test() {
      tests.incrementAndGet();
    }
  }

  public static class Hooked extends Base implements IConfigurable {
    @Override
    public void run(IConfigureCallBack callback, ITestResult result) {
      Base instance = (Base) result.getInstance();
      instance.hooks.incrementAndGet();
      String mode = result.getTestContext().getCurrentXmlTest().getParameter("mode");
      if (mode.equals("external-interrupt")) {
        Thread caller = Thread.currentThread();
        Thread interrupter =
            new Thread(
                () -> {
                  try {
                    if (instance.entered.await(5, TimeUnit.SECONDS)) {
                      caller.interrupt();
                    }
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                  }
                });
        instance.workers.add(interrupter);
        interrupter.start();
        try {
          callback.runConfigurationMethod(result);
          instance.externalInterruptPreserved = caller.isInterrupted();
        } finally {
          // This fixture owns the external interrupt and clears it after checking preservation.
          Thread.interrupted();
        }
      } else {
        callback.runConfigurationMethod(result);
        if (mode.endsWith("retry") && result.getThrowable() != null) {
          callback.runConfigurationMethod(result);
        }
      }
    }
  }

  public static class Plain extends Base {}
}
