package org.testng;

import java.util.List;

/**
 * A listener that changes the list of test methods that TestNG runs in a {@code <test>}.
 *
 * <p>TestNG calls {@code intercept} before it runs the test methods of a {@code <test>}. TestNG
 * gives each interceptor the list that the interceptor before it returned. The first list holds the
 * test methods that the {@code <test>} selects. It also holds the methods that depend on other
 * methods, and the methods that other methods depend on. The interceptor returns the methods to
 * run, in the order that it wants.
 *
 * <p>By default, the interceptors of the user run after the one of TestNG that applies {@code
 * preserve-order}. An interceptor that runs before it, because of a negative {@link
 * ITestNGListener#listenerOrder()} or of a {@code ListenerComparator}, can lose its order: TestNG
 * then puts the methods back in the order of their {@code <include>} tags.
 *
 * <p>TestNG can still change that order. A method that must run after another method still does,
 * wherever the list puts it. The order that {@code preserve-order} or {@code group-by-instances}
 * sets can also win over the list. In a parallel {@code <test>}, methods can run at the same time.
 *
 * <p>{@link ITestNGMethod#upstreamDependencies()} gives the methods that a method must run after.
 * {@link ITestNGMethod#downstreamDependencies()} gives the methods that must run after it. TestNG
 * fills them in before it calls {@code intercept}. They cover the {@code dependsOnMethods} and
 * {@code dependsOnGroups} attributes. The order of {@code preserve-order} and {@code
 * group-by-instances} is not a dependency. So the interceptor can drop a method that only that
 * order covers.
 *
 * <p>A method that is not in the returned list does not run. But the run can end with a {@link
 * TestNGException} in these cases:
 *
 * <ul>
 *   <li>A method in the list names a method in {@code dependsOnMethods}, and the list has no method
 *       with that name.
 *   <li>A method in the list names a group in {@code dependsOnGroups}, and the list has no method
 *       of that group.
 * </ul>
 *
 * <p>When the method that depends sets {@code ignoreMissingDependencies = true}, it runs without
 * the missing methods.
 *
 * <p>The returned list can have any size. It can be empty, and it can hold methods that were not in
 * the list that TestNG gave.
 *
 * <p>An interceptor can store values with {@link ITestContext#setAttribute(String, Object)}. A
 * reporter can read them later.
 *
 * @author cbeust
 */
public interface IMethodInterceptor extends ITestNGListener {

  /**
   * Returns the test methods to run, in the order to run them.
   *
   * @param methods the test methods. For the first interceptor, they are the test methods of the
   *     {@code <test>}. A later interceptor gets the list that the one before it returned.
   * @param context the test context of the {@code <test>}.
   * @return the test methods to run.
   */
  List<IMethodInstance> intercept(List<IMethodInstance> methods, ITestContext context);
}
