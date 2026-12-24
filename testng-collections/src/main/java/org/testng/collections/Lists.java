package org.testng.collections;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

public final class Lists {

  private Lists() {}

  /** @deprecated Use {@code new ArrayList<>()} instead. */
  // The ReportPortal agent (agent-java-testng 5.6.8) still calls this method. Remove it once a
  // release of the agent no longer does.
  @Deprecated(forRemoval = true, since = "7.13.0")
  @SuppressWarnings("InlineMeSuggester") // @InlineMe would add a dependency to the published pom.
  public static <K> List<K> newArrayList() {
    return new ArrayList<>();
  }

  public static <K> List<K> intersection(List<K> list1, List<K> list2) {
    return list1.stream().filter(list2::contains).collect(Collectors.toList());
  }

  public static <K> List<K> merge(Collection<K> l1, Collection<K> l2) {
    List<K> result = new ArrayList<>(l1);
    result.addAll(l2);
    return result;
  }

  /**
   * Utility method that merges two lists by applying the provided condition.
   *
   * @param <T> - The generic type
   * @param l1 - The first list
   * @param condition - The condition that is used to determine if an element is to be added or not.
   * @param lists - The lists which are to be merged into the first list
   * @return - The merged list.
   */
  @SafeVarargs
  public static <T> List<T> merge(List<T> l1, BiPredicate<T, T> condition, List<T>... lists) {
    List<T> result = new ArrayList<>(l1);
    Arrays.stream(lists)
        .flatMap(Collection::stream)
        .forEach(
            eachItem -> {
              boolean exists = result.stream().anyMatch(e -> condition.test(e, eachItem));
              if (!exists) {
                result.add(eachItem);
              }
            });
    return result;
  }
}
