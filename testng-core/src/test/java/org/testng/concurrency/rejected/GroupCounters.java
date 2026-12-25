package org.testng.concurrency.rejected;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts the runs of the {@code @BeforeGroups} and {@code @AfterGroups} methods of a sample. A
 * sample can also record in which order its methods end.
 */
final class GroupCounters {

  final AtomicInteger beforeGroups = new AtomicInteger();
  final AtomicInteger afterGroups = new AtomicInteger();
  final List<String> events = new CopyOnWriteArrayList<>();

  void reset() {
    beforeGroups.set(0);
    afterGroups.set(0);
    events.clear();
  }
}
