package org.testng.internal.invokers;

import org.testng.IInvokedMethodListener;

/**
 * Names the method of an {@link IInvokedMethodListener} to call.
 *
 * @author Ansgar Konermann
 */
public enum InvokedMethodListenerMethod {
  /** Call {@code beforeInvocation}. */
  BEFORE_INVOCATION,
  /** Call {@code afterInvocation}. */
  AFTER_INVOCATION
}
