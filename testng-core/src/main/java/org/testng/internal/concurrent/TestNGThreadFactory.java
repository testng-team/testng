package org.testng.internal.concurrent;

import java.util.Collection;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * A thread factory that TestNG passes to {@code IExecutorServiceFactory#create}. Each thread name
 * is {@code TestNG-}, then the name of the factory, then {@code -} and a number. The factory
 * remembers the threads that it creates.
 */
public class TestNGThreadFactory implements ThreadFactory {

  private final AtomicInteger threadNumber;
  private final String name;
  private final Set<Thread> threads = Collections.newSetFromMap(new WeakHashMap<>());

  /**
   * Creates a factory that numbers its threads from 1.
   *
   * @param name the name of the factory. It is part of each thread name.
   */
  public TestNGThreadFactory(String name) {
    this(name, new AtomicInteger(1));
  }

  /**
   * Creates a factory that takes the numbers of its threads from {@code threadNumber}. Other
   * factories can share that counter.
   *
   * @param name the name of the factory. It is part of each thread name.
   * @param threadNumber the counter that gives the next thread number.
   */
  TestNGThreadFactory(String name, AtomicInteger threadNumber) {
    this.name = ThreadUtil.THREAD_NAME + "-" + name + "-";
    this.threadNumber = threadNumber;
  }

  /**
   * Returns the threads of this factory that are still alive. The factory holds its threads by weak
   * reference, so it does not keep an ended thread in memory.
   *
   * @return the live threads.
   */
  public Collection<Thread> getRunningThreads() {
    return threads.stream().filter(Thread::isAlive).collect(Collectors.toList());
  }

  @Override
  public Thread newThread(Runnable r) {
    Thread thread = new Thread(r, name + threadNumber.getAndIncrement());
    threads.add(thread);
    return thread;
  }
}
