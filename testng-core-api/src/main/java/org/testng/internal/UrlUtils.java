package org.testng.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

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
   * Returns the path of a {@code file:} URL.
   *
   * @param url the URL. It does not have to be a correct URI. For example, a class loader can add a
   *     package with escapes to a URL with a space.
   * @return the path.
   */
  public static Path toPath(URL url) {
    try {
      return Path.of(url.toURI());
    } catch (URISyntaxException e) {
      return toPath(url, decode(textAfterScheme(url)));
    }
  }

  /**
   * Returns the path of a {@code file:} URL that {@link java.io.File#toURL()} made. That method
   * does not escape a character, so {@code %20} in the URL is {@code %20} in the path.
   *
   * @param url the URL.
   * @return the path.
   */
  public static Path toPathWithoutEscapes(URL url) {
    return toPath(url, textAfterScheme(url));
  }

  private static String textAfterScheme(URL url) {
    // Not getPath(): it stops at a "?" or a "#", which are part of the name here.
    return url.toString().substring("file:".length());
  }

  private static Path toPath(URL url, String path) {
    try {
      return Path.of(new URI("file", null, path, null));
    } catch (URISyntaxException e) {
      throw new IllegalArgumentException("Not the URL of a file: " + url, e);
    }
  }
}
