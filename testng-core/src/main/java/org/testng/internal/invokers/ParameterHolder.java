package org.testng.internal.invokers;

import java.util.Iterator;
import org.jspecify.annotations.Nullable;
import org.testng.IDataProviderMethod;
import org.testng.internal.collections.CloseableIterator;

/** Holds the parameter values of a test method, and their {@link ParameterOrigin}. */
public class ParameterHolder implements AutoCloseable {
  /** Where the parameter values come from. */
  public enum ParameterOrigin {
    /** A data provider. */
    ORIGIN_DATA_PROVIDER,
    /**
     * No data provider, and testng.xml has {@code <parameter>} tags in the scope of the method. The
     * method does not need to use them.
     */
    ORIGIN_XML,
    /**
     * No data provider, and testng.xml has no {@code <parameter>} tags in the scope of the method.
     * The method can still get native values, such as an {@code ITestContext}, and
     * {@code @Optional} values.
     */
    NATIVE
  }

  final @Nullable IDataProviderMethod dataProviderHolder;

  /**
   * The rows of parameter values. A {@code null} row is a skipped position. See {@link
   * org.testng.internal.FilteredParameters}. The type of the values in a row does not allow {@code
   * null}, but a data provider can give {@code null} values. The type does not show this.
   */
  public final Iterator<Object @Nullable []> parameters;

  final ParameterOrigin origin;

  /**
   * The source of {@link #parameters} that can be closed, or {@code null}. TestNG keeps it apart
   * from {@link #parameters}, because {@code FilteredParameters} and {@code
   * IDataProviderInterceptor}s can wrap {@link #parameters}. So TestNG closes the source however
   * the rows were wrapped, and however many rows were read.
   */
  private final @Nullable CloseableIterator<Object @Nullable []> closeableSource;

  /**
   * Creates a holder with no source to close.
   *
   * @param parameters the rows of parameter values.
   * @param origin where the values come from.
   * @param dph the data provider, or {@code null}.
   */
  public ParameterHolder(
      Iterator<Object @Nullable []> parameters,
      ParameterOrigin origin,
      @Nullable IDataProviderMethod dph) {
    this(parameters, origin, dph, null);
  }

  /**
   * Creates a holder.
   *
   * @param parameters the rows of parameter values.
   * @param origin where the values come from.
   * @param dph the data provider, or {@code null}.
   * @param closeableSource the source of the rows to close, or {@code null}.
   */
  public ParameterHolder(
      Iterator<Object @Nullable []> parameters,
      ParameterOrigin origin,
      @Nullable IDataProviderMethod dph,
      @Nullable CloseableIterator<Object @Nullable []> closeableSource) {
    super();
    this.parameters = parameters;
    this.origin = origin;
    this.dataProviderHolder = dph;
    this.closeableSource = closeableSource;
  }

  /**
   * Closes the source of a data provider that loads its rows as they are read, such as a {@code
   * Stream}. It does nothing when there is no source. Otherwise it calls {@code close()} on the
   * source. TestNG builds the source as a {@link
   * org.testng.internal.collections.ResourceAwareIterator}. That iterator does nothing at a second
   * call. It only logs a warning for a failure, except a {@code VirtualMachineError} or a {@code
   * ThreadDeath}, which goes to the caller.
   */
  @Override
  public void close() {
    if (closeableSource != null) {
      closeableSource.close();
    }
  }
}
