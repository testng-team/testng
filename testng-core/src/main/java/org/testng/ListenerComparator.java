package org.testng;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Sets the order in which TestNG runs its listeners.
 *
 * <p>A listener can ask for a place with {@link ITestNGListener#listenerOrder()}. The comparator
 * has the final say: TestNG uses that number only for the listeners that the comparator finds
 * equal. To follow the numbers first, and to order only the listeners that return the same number,
 * write:
 *
 * <pre>{@code
 * Comparator<ITestNGListener> comparator =
 *     Comparator.comparingInt(ITestNGListener::listenerOrder).thenComparing(mine);
 * testng.setListenerComparator(comparator::compare);
 * }</pre>
 *
 * <p>TestNG does <em>not</em> use it to order the {@link IReporter} implementations.
 *
 * <p>You can give TestNG an implementation in two ways:
 *
 * <ol>
 *   <li>Call {@link TestNG#setListenerComparator(ListenerComparator)} when you run TestNG from
 *       code.
 *   <li>Use the {@code -listenercomparator} option when you run TestNG from the command line or
 *       from a build tool.
 * </ol>
 */
@FunctionalInterface
public interface ListenerComparator extends Comparator<ITestNGListener> {
  /**
   * Returns the listeners of a list in the order of a comparator, then in the order of {@link
   * ITestNGListener#listenerOrder()}.
   *
   * @param list the listeners to sort.
   * @param comparator the comparator, or {@code null} to use only the numbers of the listeners.
   *     Listeners that both find equal keep their order in {@code list}.
   * @return a read-only list. It is a sorted copy of {@code list}. When {@code comparator} is
   *     {@code null} and no listener asks for a place, it is a view of {@code list}, not a copy.
   */
  static <T extends ITestNGListener> List<T> sort(
      List<T> list, @Nullable ListenerComparator comparator) {
    if (comparator == null && list.stream().allMatch(each -> orderOf(each) == 0)) {
      return Collections.unmodifiableList(list);
    }
    List<T> original = new ArrayList<>(list);
    sortInPlace(original, comparator);
    return Collections.unmodifiableList(original);
  }

  /**
   * Returns the listeners of a collection in the order of a comparator, then in the order of {@link
   * ITestNGListener#listenerOrder()}.
   *
   * @param list the listeners to sort.
   * @param comparator the comparator, or {@code null} to use only the numbers of the listeners.
   *     Listeners that both find equal keep their order in {@code list}.
   * @return a read-only collection. It is a sorted copy of {@code list}. When {@code comparator} is
   *     {@code null} and no listener asks for a place, it is a view of {@code list}, not a copy.
   */
  static <T extends ITestNGListener> Collection<T> sort(
      Collection<T> list, @Nullable ListenerComparator comparator) {
    if (comparator == null && list.stream().allMatch(each -> orderOf(each) == 0)) {
      return Collections.unmodifiableCollection(list);
    }
    List<T> original = new ArrayList<>(list);
    sortInPlace(original, comparator);
    return Collections.unmodifiableCollection(original);
  }

  /** The sorts are stable, so the second one keeps the order of the first for equal listeners. */
  private static void sortInPlace(
      List<? extends ITestNGListener> list, @Nullable ListenerComparator comparator) {
    list.sort(Comparator.comparingInt(ListenerComparator::orderOf));
    if (comparator != null) {
      list.sort(comparator);
    }
  }

  /** A list can hold a {@code null} listener, which asks for no place. */
  private static int orderOf(@Nullable ITestNGListener listener) {
    return listener == null ? 0 : listener.listenerOrder();
  }
}
