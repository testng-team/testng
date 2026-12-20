package org.testng.thread;

import java.util.concurrent.ExecutorService;

/**
 * An {@link ExecutorService} that a caller starts with {@link #run()}.
 *
 * @deprecated Deprecated since TestNG 7.9.0. No code in TestNG uses this interface.
 */
@Deprecated
public interface ITestNGThreadPoolExecutor extends ExecutorService {

  /** Starts the execution. */
  void run();
}
