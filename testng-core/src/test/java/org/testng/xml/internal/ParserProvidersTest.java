package org.testng.xml.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.Test;
import org.testng.xml.ISuiteParser;
import org.testng.xml.XmlSuite;

/** GITHUB-2736. The parsers come from the context class loader and from the one of TestNG. */
public class ParserProvidersTest {

  @Test(description = "GITHUB-2736")
  public void aParserThatBothClassLoadersFindIsLoadedOnce() throws Exception {
    First.instances = 0;
    Path firstOnly = services(First.class);
    Path both = services(Second.class, First.class);
    try (URLClassLoader context = loader(firstOnly);
        URLClassLoader testng = loader(both)) {

      List<ISuiteParser> parsers = Parser.loadParsers(context, testng);

      // The tests of this module register a parser too, and both class loaders find it.
      // The parser of the context class loader stays in front.
      assertThat(parsers)
          .filteredOn(parser -> parser instanceof First || parser instanceof Second)
          .hasExactlyElementsOfTypes(First.class, Second.class);
      assertThat(First.instances).isEqualTo(1);
    } finally {
      delete(firstOnly);
      delete(both);
    }
  }

  private static URLClassLoader loader(Path directory) throws Exception {
    return new URLClassLoader(
        new URL[] {directory.toUri().toURL()}, ParserProvidersTest.class.getClassLoader());
  }

  private static Path services(Class<?>... parsers) throws Exception {
    Path directory = Files.createTempDirectory("parser-providers");
    Path file = directory.resolve("META-INF/services/" + ISuiteParser.class.getName());
    Files.createDirectories(file.getParent());
    Files.write(file, Stream.of(parsers).map(Class::getName).toList());
    return directory;
  }

  private static void delete(Path directory) throws Exception {
    Files.delete(directory.resolve("META-INF/services/" + ISuiteParser.class.getName()));
    Files.delete(directory.resolve("META-INF/services"));
    Files.delete(directory.resolve("META-INF"));
    Files.delete(directory);
  }

  /** Both parsers accept the same file, so only their classes tell them apart. */
  public static class First implements ISuiteParser {
    static int instances;

    public First() {
      instances++;
    }

    @Override
    public XmlSuite parse(String filePath, @Nullable InputStream is, boolean loadClasses) {
      return new XmlSuite();
    }

    @Override
    public boolean accept(String fileName) {
      return fileName.endsWith(".same");
    }
  }

  public static class Second implements ISuiteParser {

    @Override
    public XmlSuite parse(String filePath, @Nullable InputStream is, boolean loadClasses) {
      return new XmlSuite();
    }

    @Override
    public boolean accept(String fileName) {
      return fileName.endsWith(".same");
    }
  }
}
