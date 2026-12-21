package org.testng.concurrency.rejected;

import java.util.concurrent.atomic.AtomicInteger;

/** Counts the runs of the {@code @BeforeGroups} and {@code @AfterGroups} methods of a sample. */
final class GroupCounters {

  final AtomicInteger beforeGroups = new AtomicInteger();
  final AtomicInteger afterGroups = new AtomicInteger();

  void reset() {
    beforeGroups.set(0);
    afterGroups.set(0);
  }
}
