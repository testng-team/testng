package org.testng.internal.protocols;

public class UnhandledIOException extends RuntimeException {

  public UnhandledIOException(Throwable cause) {
    super(cause);
  }

  public UnhandledIOException(String message, Throwable cause) {
    super(message, cause);
  }
}
