package org.testng.reporters;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

/** Helper methods for files. */
public final class Files {

  private Files() {
    // Prevent instances of this class.
  }

  /**
   * Reads a stream as UTF-8 text. It joins the lines with {@code \n}. So it drops a line break at
   * the end of the text, and it changes each {@code \r\n} or {@code \r} to {@code \n}. It does not
   * close the stream.
   *
   * @param is the stream to read.
   * @return the text.
   * @throws IOException this method declares it, but an error while reading throws an {@link
   *     java.io.UncheckedIOException}.
   */
  public static String readFile(InputStream is) throws IOException {
    return new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))
        .lines()
        .collect(Collectors.joining("\n"));
  }
}
