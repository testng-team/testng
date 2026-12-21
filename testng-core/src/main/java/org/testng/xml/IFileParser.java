package org.testng.xml;

import java.io.InputStream;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;

/**
 * Reads a suite file into an object.
 *
 * @param <T> the type of the object that the parser returns
 */
public interface IFileParser<T> {

  /**
   * Reads a suite file.
   *
   * @param filePath the path or URI of the file
   * @param is a stream to read, or {@code null}. For a path with the {@code file:} scheme or no
   *     scheme, {@code Parser} opens the file. When {@code Parser} itself was given a stream, it
   *     passes that stream instead, also for each child suite (GITHUB-3881). For any other path it
   *     passes {@code null}, and the parser must read the source itself.
   * @param loadClasses whether to load the classes that the file names
   * @return the object that the file describes
   * @throws TestNGException for some failures. {@link SuiteXmlParser} throws it for a {@code
   *     SAXException} or an {@code IOException}. Other failures can come as other runtime
   *     exceptions or errors.
   */
  T parse(String filePath, @Nullable InputStream is, boolean loadClasses) throws TestNGException;
}
