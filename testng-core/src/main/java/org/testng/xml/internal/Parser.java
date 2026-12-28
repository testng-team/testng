package org.testng.xml.internal;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.xml.IFileParser;
import org.testng.xml.IPostProcessor;
import org.testng.xml.ISuiteParser;
import org.testng.xml.SuiteXmlParser;
import org.testng.xml.XmlSuite;

/**
 * Reads a TestNG suite file into an {@link XmlSuite}, together with the suite files that its {@code
 * <suite-files>} tag names. For each file, it uses the first {@link ISuiteParser} from {@link
 * ServiceLoader} that accepts the file. When none accepts it, it uses {@link SuiteXmlParser}.
 */
@SuppressWarnings("unused")
public class Parser {

  /** The file name of the TestNG DTD. */
  public static final String TESTNG_DTD = "testng-1.1.dtd";

  /** The old URL of the TestNG DTD, on beust.com. */
  // Public because the TestNG Eclipse plugin uses it.
  public static final String OLD_TESTNG_DTD_URL = "https://beust.com/testng/" + TESTNG_DTD;

  /** The URL of the TestNG DTD. */
  // Public because the TestNG Eclipse plugin uses it.
  public static final String TESTNG_DTD_URL = "https://testng.org/" + TESTNG_DTD;

  /**
   * The URL of the TestNG DTD. {@code TestNGContentHandler} fetches the DTD from here when it is
   * not on the classpath. The value is the same as {@link #TESTNG_DTD_URL}.
   */
  public static final String HTTPS_TESTNG_DTD_URL = "https://testng.org/" + TESTNG_DTD;

  /** The file name of the suite when none is given: {@code testng.xml}. */
  public static final String DEFAULT_FILENAME = "testng.xml";

  private static final Pattern WINDOWS_PATH = Pattern.compile("[A-Za-z]:[/\\\\]");

  private static final ISuiteParser DEFAULT_FILE_PARSER = new SuiteXmlParser();

  // The context class loader does not always see the parsers next to TestNG. In OSGi, testng-yaml
  // is
  // a fragment of the TestNG bundle, so only the class loader of that bundle finds its parser.
  private static final List<ISuiteParser> PARSERS =
      loadParsers(
          Thread.currentThread().getContextClassLoader(), ISuiteParser.class.getClassLoader());

  /**
   * The file name of the suite to parse, or {@link #DEFAULT_FILENAME} when the parser was not given
   * one.
   */
  private String m_fileName;

  private @Nullable InputStream m_inputStream;
  private @Nullable IPostProcessor m_postProcessor;

  private boolean m_loadClasses = true;
  private boolean lastParseFailedInChildSuite;

  /**
   * Creates a parser for the suite file at a path.
   *
   * @param fileName the path or URI of the suite file, or {@code null} for {@link
   *     #DEFAULT_FILENAME} in the current folder
   */
  public Parser(@Nullable String fileName) {
    init(fileName, null);
  }

  /** Creates a parser for {@link #DEFAULT_FILENAME} in the current folder. */
  public Parser() {
    init(null, null);
  }

  /**
   * Creates a parser that reads the root suite from a stream. The parser uses {@link
   * #DEFAULT_FILENAME} in the current folder as the name of the file. Each child suite that is a
   * local file also gets this stream, so reading that child fails (GITHUB-3881).
   *
   * @param is the contents of the root suite
   */
  public Parser(InputStream is) {
    init(null, is);
  }

  private void init(@Nullable String fileName, @Nullable InputStream is) {
    m_fileName = fileName != null ? fileName : DEFAULT_FILENAME;
    m_inputStream = is;
  }

  /**
   * Sets the processor that changes the suites before {@link #parse()} returns them.
   *
   * @param processor the processor, or {@code null} for none
   */
  public void setPostProcessor(@Nullable IPostProcessor processor) {
    m_postProcessor = processor;
  }

  /**
   * Sets whether the parse loads the classes that the suite files name.
   *
   * @param loadClasses false to read the suite files without loading their classes
   */
  public void setLoadClasses(boolean loadClasses) {
    m_loadClasses = loadClasses;
  }

  /**
   * Loads the parsers that two class loaders find. The parsers of the first one come first. A
   * parser class that both find is loaded once.
   */
  static List<ISuiteParser> loadParsers(@Nullable ClassLoader first, @Nullable ClassLoader second) {
    List<ServiceLoader.Provider<ISuiteParser>> providers =
        new ArrayList<>(ServiceLoader.load(ISuiteParser.class, first).stream().toList());
    Set<Class<?>> known =
        providers.stream().map(ServiceLoader.Provider::type).collect(Collectors.toSet());
    ServiceLoader.load(ISuiteParser.class, second).stream()
        .filter(provider -> !known.contains(provider.type()))
        .forEach(providers::add);
    return providers.stream().map(ServiceLoader.Provider::get).toList();
  }

  private static IFileParser getParser(String fileName) {
    for (ISuiteParser parser : PARSERS) {
      if (parser.accept(fileName)) {
        return parser;
      }
    }

    if (!hasFileScheme(fileName)) {
      // The XML parser reads only files.
      throw new TestNGException("No parser found for the suite " + fileName);
    }
    if (fileName.endsWith(".yaml") || fileName.endsWith(".yml")) {
      // The XML parser would report a syntax error, which does not name the missing dependency.
      throw new TestNGException(
          "No parser found for the YAML suite file "
              + fileName
              + ". Add the org.testng:testng-yaml dependency.");
    }
    return DEFAULT_FILE_PARSER;
  }

  /**
   * Reads the suite file, and each suite file that a {@code <suite-files>} tag names.
   *
   * @return a list with the root suite. Each other suite is in the {@link
   *     XmlSuite#getChildSuites()} of a suite that names it. With a post processor, the list that
   *     the processor returns.
   * @throws IOException when a suite file does not exist or cannot be opened. A parser such as
   *     {@link SuiteXmlParser} reports a failure while it reads an opened file as a {@code
   *     TestNGException}.
   */
  public Collection<XmlSuite> parse() throws IOException {
    lastParseFailedInChildSuite = false;
    // Each suite that is read goes in this list, by its real path. A path that is already in
    // this list is not queued again.
    List<String> processedSuites = new ArrayList<>();
    XmlSuite resultSuite = null;

    List<String> toBeParsed = new ArrayList<>();
    List<String> toBeAdded = new ArrayList<>();
    List<String> toBeRemoved = new ArrayList<>();

    toBeParsed.add(rootSuite());

    // The parent suites of each child suite, by the path of the child.
    Map<String, Queue<XmlSuite>> childToParentMap = new HashMap<>();
    while (!toBeParsed.isEmpty()) {

      for (String currentFile : toBeParsed) {
        XmlSuite currentXmlSuite;
        try {
          currentXmlSuite = read(currentFile);
        } catch (IOException | RuntimeException e) {
          lastParseFailedInChildSuite = !processedSuites.isEmpty();
          throw e;
        }
        currentXmlSuite.setParsed(true);
        processedSuites.add(currentFile);
        toBeRemoved.add(currentFile);

        if (childToParentMap.containsKey(currentFile)) {
          XmlSuite parentSuite = childToParentMap.get(currentFile).remove();
          // Set the parent of the child.
          currentXmlSuite.setParentSuite(parentSuite);
          // Add the child to the parent.
          parentSuite.getChildSuites().add(currentXmlSuite);
        }

        if (null == resultSuite) {
          resultSuite = currentXmlSuite;
        }

        List<String> suiteFiles = currentXmlSuite.getSuiteFiles();
        if (!suiteFiles.isEmpty()) {
          for (String path : suiteFiles) {
            String childFile;
            try {
              childFile = childSuite(currentFile, path);
            } catch (IOException | RuntimeException e) {
              lastParseFailedInChildSuite = true;
              throw e;
            }
            if (!processedSuites.contains(childFile)) {
              toBeAdded.add(childFile);
              if (childToParentMap.containsKey(childFile)) {
                childToParentMap.get(childFile).add(currentXmlSuite);
              } else {
                Queue<XmlSuite> parentQueue = new ArrayDeque<>();
                parentQueue.add(currentXmlSuite);
                childToParentMap.put(childFile, parentQueue);
              }
            }
          }
        }
      }

      // Update the files to read before the next pass of the loop.
      toBeParsed.removeAll(toBeRemoved);
      toBeRemoved = new ArrayList<>();

      toBeParsed.addAll(toBeAdded);
      toBeAdded = new ArrayList<>();
    }

    // The list holds only the root suite. Each other suite is a child suite of a suite that names
    // it.
    List<XmlSuite> resultList = new ArrayList<>();
    resultList.add(resultSuite);

    if (m_postProcessor != null) {
      return m_postProcessor.process(resultList);
    } else {
      return resultList;
    }
  }

  /** Returns the real path of the root suite, or its URI when it is not a file. */
  private String rootSuite() throws IOException {
    if (!hasFileScheme(m_fileName)) {
      return m_fileName;
    }
    Path path = toPath(m_fileName);
    // With a stream, the path is only a name. The file does not have to exist.
    boolean onlyAName = m_inputStream != null && !Files.exists(path);
    return (onlyAName ? path.toAbsolutePath() : path.toRealPath()).toString();
  }

  /**
   * Returns the real path of a child suite, or its URI when it is not a file. A relative path is
   * relative to the folder of the parent suite. When there is no such file there, it is relative to
   * the current folder.
   */
  private static String childSuite(String parentSuite, String childSuite) throws IOException {
    if (!hasFileScheme(childSuite)) {
      return childSuite;
    }
    Path path = toPath(childSuite);
    if (hasFileScheme(parentSuite)) {
      Path besideParent = Path.of(parentSuite).resolveSibling(path);
      if (Files.exists(besideParent)) {
        return besideParent.toRealPath().toString();
      }
    }
    return path.toRealPath().toString();
  }

  private XmlSuite read(String suite) throws IOException {
    IFileParser<XmlSuite> parser = getParser(suite);
    if (!hasFileScheme(suite)) {
      return parser.parse(suite, null, m_loadClasses);
    }
    if (m_inputStream != null) {
      return parser.parse(suite, m_inputStream, m_loadClasses);
    }
    // Not every parser closes the stream. On Windows, nobody can delete the file until then.
    try (InputStream file = Files.newInputStream(Path.of(suite))) {
      return parser.parse(suite, file, m_loadClasses);
    }
  }

  /** Reads a path, or a URI with the {@code file:} scheme. */
  private static Path toPath(String file) {
    URI uri = constructURI(file);
    if (uri == null || uri.getScheme() == null) {
      return Path.of(file);
    }
    // A URI such as "file:child.xml" has a relative path, which Path.of(URI) rejects.
    return uri.isOpaque() ? Path.of(uri.getSchemeSpecificPart()) : Path.of(uri);
  }

  /**
   * Tells whether the last parse failed in a suite that a {@code <suite-file>} tag names.
   *
   * @return true when the last parse failed after it had read the root suite
   */
  public boolean lastParseFailedInChildSuite() {
    return lastParseFailedInChildSuite;
  }

  /**
   * Tells whether a path has the {@code file:} scheme or no scheme.
   *
   * @param uri the path or URI to check
   * @return true when it has the {@code file:} scheme or no scheme. Also true for a Windows path
   *     that starts with a drive letter, and when {@link URI#create(String)} cannot read the text.
   */
  public static boolean hasFileScheme(String uri) {
    URI constructedURI = constructURI(uri);
    if (constructedURI == null) {
      // The text is not a URI, so this code treats it as a file.
      return true;
    }
    String scheme = constructedURI.getScheme();
    // A URI with the "file" scheme is a file. A URI with no scheme is a local path.
    return scheme == null || "file".equalsIgnoreCase(scheme);
  }

  /**
   * Same as {@link #parse()}, but returns a {@link List}.
   *
   * @return a new list with what {@link #parse()} returns
   * @throws IOException when a suite file does not exist or cannot be opened. A parser such as
   *     {@link SuiteXmlParser} reports a failure while it reads an opened file as a {@code
   *     TestNGException}.
   */
  public List<XmlSuite> parseToList() throws IOException {
    return new ArrayList<>(parse());
  }

  /**
   * Reads a suite file and the suite files that it names. See {@link #parse()}.
   *
   * @param suite the path or URI of the suite file, or {@code null} for {@link #DEFAULT_FILENAME}
   * @param processor the processor that changes the suites before they are returned
   * @return what {@link #parse()} returns
   * @throws IOException when a suite file does not exist or cannot be opened. A parser such as
   *     {@link SuiteXmlParser} reports a failure while it reads an opened file as a {@code
   *     TestNGException}.
   */
  public static Collection<XmlSuite> parse(@Nullable String suite, IPostProcessor processor)
      throws IOException {
    return newParser(suite, processor).parse();
  }

  /**
   * Reads a suite from a stream. See {@link #Parser(InputStream)}.
   *
   * @param is the contents of the root suite
   * @param processor the processor that changes the suites before they are returned
   * @return what {@link #parse()} returns
   * @throws IOException when a child suite does not exist. This method opens no file, so a failure
   *     to read a suite comes as a {@code TestNGException}.
   */
  public static Collection<XmlSuite> parse(InputStream is, IPostProcessor processor)
      throws IOException {
    return newParser(is, processor).parse();
  }

  /**
   * Tells whether a parser accepts the file: an {@link ISuiteParser} from {@link ServiceLoader}, or
   * {@link SuiteXmlParser}.
   *
   * @param fileName the path or URI of the suite file
   * @return true when a parser accepts the file
   */
  public static boolean canParse(String fileName) {
    for (ISuiteParser parser : PARSERS) {
      if (parser.accept(fileName)) {
        return true;
      }
    }

    return DEFAULT_FILE_PARSER.accept(fileName);
  }

  private static Parser newParser(@Nullable String path, @Nullable IPostProcessor processor) {
    Parser result = new Parser(path);
    result.setPostProcessor(processor);
    return result;
  }

  private static Parser newParser(InputStream is, IPostProcessor processor) {
    Parser result = new Parser(is);
    result.setPostProcessor(processor);
    return result;
  }

  /** Returns null for a text that is not a URI, and for a Windows path such as C:/testng.xml. */
  private static @Nullable URI constructURI(String text) {
    // URI takes the drive letter for a scheme.
    if (WINDOWS_PATH.matcher(text).lookingAt()) {
      return null;
    }
    try {
      return URI.create(text);
    } catch (Exception e) {
      return null;
    }
  }
}
