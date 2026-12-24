package org.testng.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.testng.internal.protocols.UnhandledIOException;

/** Reads the paths in URLs. */
public final class UrlUtils {

  private UrlUtils() {}

  /**
   * Replaces the percent escapes in a part of a URL.
   *
   * <p>{@link URLDecoder} is for HTML forms, where a plus sign is a space. In the path of a URL, a
   * plus sign is a plus sign.
   *
   * @param text the text with escapes.
   * @return the text without escapes.
   */
  public static String decode(String text) {
    return URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
  }

  /**
   * Returns the path of a {@code file:} URL. As for the JVM, {@code file:a/b} is relative to the
   * current folder.
   *
   * @param url the URL. It does not have to be a correct URI. For example, a class loader can add a
   *     package with escapes to a URL with a space.
   * @return the path.
   * @throws UnhandledIOException when the URL is not a path, for example because it has a query.
   */
  public static Path toPath(URL url) {
    try {
      if (url.getQuery() != null || url.getRef() != null) {
        throw new IllegalArgumentException("The URL has a query or a fragment");
      }
      String path = url.getPath();
      boolean relative = !path.isEmpty() && !path.startsWith("/");
      return relative ? Path.of(decode(path)) : Path.of(toUri(url));
    } catch (IllegalArgumentException e) {
      throw notAPath(url, e);
    }
  }

  private static URI toUri(URL url) {
    if ("localhost".equalsIgnoreCase(url.getHost())) {
      return fileUri(decode(url.getPath()));
    }
    try {
      return url.toURI();
    } catch (URISyntaxException e) {
      return fileUri(decode(textAfterScheme(url)));
    }
  }

  /**
   * Returns the path of a {@code file:} URL that {@link java.io.File#toURL()} made. That method
   * does not escape a character, so {@code %20} in the URL is {@code %20} in the path.
   *
   * @param url the URL.
   * @return the path.
   * @throws UnhandledIOException when the URL is not a path.
   */
  public static Path toPathWithoutEscapes(URL url) {
    try {
      return Path.of(fileUri(textAfterScheme(url)));
    } catch (IllegalArgumentException e) {
      throw notAPath(url, e);
    }
  }

  private static String textAfterScheme(URL url) {
    // Not getPath(): it stops at a "?" or a "#", which are part of the name here.
    return url.toString().substring("file:".length());
  }

  private static URI fileUri(String path) {
    try {
      return new URI("file", null, path, null);
    } catch (URISyntaxException e) {
      throw new IllegalArgumentException(e);
    }
  }

  private static UnhandledIOException notAPath(URL url, IllegalArgumentException cause) {
    return new UnhandledIOException("Not the URL of a directory or a file: " + url, cause);
  }
}
