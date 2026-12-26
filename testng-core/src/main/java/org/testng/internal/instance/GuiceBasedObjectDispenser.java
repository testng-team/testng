package org.testng.internal.instance;

import com.google.inject.Injector;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.ITestContext;
import org.testng.annotations.Guice;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.invokers.objects.GuiceContext;
import org.testng.internal.objects.pojo.BasicAttributes;
import org.testng.internal.objects.pojo.CreationAttributes;

/**
 * The first dispenser of the chain. It creates the object with Guice when the test class has
 * {@code @Guice}, directly or through a superclass. Without a test class, it checks the class to
 * create. It passes any other request to the next dispenser.
 *
 * <p>All instances share one lock. A request with basic attributes holds it, also while the next
 * dispenser creates the object. So only one thread at a time creates an object this way.
 */
class GuiceBasedObjectDispenser implements IObjectDispenser {

  private IObjectDispenser dispenser;
  private static final ReentrantLock lock = new ReentrantLock();

  GuiceBasedObjectDispenser(IObjectDispenser dispenser) {
    this.dispenser = dispenser;
  }

  @Override
  public void setNextDispenser(IObjectDispenser dispenser) {
    this.dispenser = dispenser;
  }

  @Override
  public @Nullable Object dispense(CreationAttributes attributes) {
    if (attributes.getBasicAttributes() == null) {
      // Without basic attributes, there is no class to check for @Guice.
      return this.dispenser.dispense(attributes);
    }
    try {
      lock.lock();
      return dispenseObject(attributes);
    } finally {
      lock.unlock();
    }
  }

  private @Nullable Object dispenseObject(CreationAttributes attributes) {
    BasicAttributes sa = attributes.getBasicAttributes();
    Class<?> rawClass = sa.getRawClass();
    IClass testClass = sa.getTestClass();
    // BasicAttributes allows two null classes, but no caller gives two. ClassImpl is the only
    // caller with no raw class, and it gives itself as the test class.
    Class<?> cls = testClass == null ? Objects.requireNonNull(rawClass) : testClass.getRealClass();
    if (cannotDispense(cls)) {
      return this.dispenser.dispense(attributes);
    }
    ITestContext ctx = attributes.getContext();
    Injector injector;
    // TODO: remove the entries that the helpers no longer use.
    if (ctx == null) {
      // Without a test context, the attributes must have a suite context. The types do not force
      // this. See GITHUB-3377.
      GuiceContext suite = Objects.requireNonNull(attributes.getSuiteContext());
      injector = new GuiceHelper(suite).getInjector(cls, suite.getInjectorFactory());
    } else {
      GuiceHelper helper = (GuiceHelper) ctx.getAttribute(GUICE_HELPER);
      if (helper == null) {
        helper = new GuiceHelper(ctx);
        ctx.setAttribute(GUICE_HELPER, helper);
      }
      injector = helper.getInjector(cls, ctx.getInjectorFactory());
    }
    if (injector == null) {
      return null;
    }
    if (rawClass != null) {
      return injector.getInstance(rawClass);
    }
    // Without a raw class, cls is the test class.
    return injector.getInstance(cls);
  }

  private static boolean cannotDispense(Class<?> clazz) {
    return AnnotationHelper.findAnnotationSuperClasses(Guice.class, clazz) == null;
  }
}
