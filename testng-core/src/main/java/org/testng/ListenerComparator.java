package org.testng;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.internal.reporters.ParameterSnapshotRecorder;

/**
 * Sets the order in which TestNG runs its listeners.
 *
 * <p>A listener can ask for a place of its own with {@link ITestNGListener#listenerOrder()}. This
 * place comes first: the comparator orders only the listeners that return the same number.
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
   * Returns the listeners of a list in the order of {@link ITestNGListener#listenerOrder()}, then
   * in the order of a comparator.
   *
   * @param list the listeners to sort.
   * @param comparator the comparator for the listeners that ask for the same place, or {@code null}
   *     to keep the order that they have in {@code list}.
   * @return a read-only list. It is a sorted copy of {@code list}. When {@code comparator} is
   *     {@code null} and no listener asks for a place, it is a view of {@code list}, not a copy.
   */
  static <T extends ITestNGListener> List<T> sort(
      List<T> list, @Nullable ListenerComparator comparator) {
    if (comparator == null && list.stream().allMatch(each -> orderOf(each) == 0)) {
      return Collections.unmodifiableList(list);
    }
    List<T> original = new ArrayList<>(list);
    original.sort(byOrderThen(comparator));
    return Collections.unmodifiableList(original);
  }

  /**
   * Returns the listeners of a collection in the order of {@link ITestNGListener#listenerOrder()},
   * then in the order of a comparator.
   *
   * @param list the listeners to sort.
   * @param comparator the comparator for the listeners that ask for the same place, or {@code null}
   *     to keep the order that they have in {@code list}.
   * @return a read-only collection. It is a sorted copy of {@code list}. When {@code comparator} is
   *     {@code null} and no listener asks for a place, it is a view of {@code list}, not a copy.
   */
  static <T extends ITestNGListener> Collection<T> sort(
      Collection<T> list, @Nullable ListenerComparator comparator) {
    if (comparator == null && list.stream().allMatch(each -> orderOf(each) == 0)) {
      return Collections.unmodifiableCollection(list);
    }
    List<T> original = new ArrayList<>(list);
    original.sort(byOrderThen(comparator));
    return Collections.unmodifiableCollection(original);
  }

  private static Comparator<ITestNGListener> byOrderThen(@Nullable ListenerComparator comparator) {
    // The other listeners read what this internal one records, so no listener comes before it.
    Comparator<ITestNGListener> byOrder =
        Comparator.<ITestNGListener, Boolean>comparing(
                listener -> !(listener instanceof ParameterSnapshotRecorder))
            .thenComparingInt(ListenerComparator::orderOf);
    return comparator == null ? byOrder : byOrder.thenComparing(comparator);
  }

  /** A list can hold a {@code null} listener, which asks for no place. */
  private static int orderOf(@Nullable ITestNGListener listener) {
    return listener == null ? 0 : listener.listenerOrder();
  }
}
