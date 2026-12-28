package org.testng.xml;

import static org.testng.internal.Utils.isStringBlank;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.xml.XMLConstants;
import org.jspecify.annotations.Nullable;
import org.testng.ITestObjectFactory;
import org.testng.TestNGException;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.UrlUtils;
import org.testng.internal.Utils;
import org.testng.internal.protocols.UnhandledIOException;
import org.testng.log4testng.Logger;
import org.testng.xml.internal.Parser;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.ext.LexicalHandler;
import org.xml.sax.helpers.DefaultHandler;

/**
 * The SAX handler that builds an {@link XmlSuite} from a suite XML file. {@link SuiteXmlParser}
 * creates one handler for each file.
 *
 * <p>The handler also resolves the TestNG DTD, from the classpath when it can. It reports
 * validation errors as the {@code testng.xml.validation} system property asks. When the file
 * declares no grammar, it logs a warning that advises one.
 *
 * @author Cedric Beust
 * @author <a href='mailto:the_mindstorm@evolva.ro'>Alexandru Popescu</a>
 */
// TODO move to internal
public class TestNGContentHandler extends DefaultHandler implements LexicalHandler {
  private static final int DTD_CONNECTION_TIMEOUT_MILLIS = 10_000;

  /** The tags that have a meaning only inside a {@code <suite>} element. */
  private static final Set<String> TAGS_INSIDE_A_SUITE =
      Set.of(
          "suite-files",
          "suite-file",
          "test",
          "parameter",
          "method-selectors",
          "method-selector",
          "selector-class",
          "script",
          "packages",
          "package",
          "classes",
          "class",
          "methods",
          "include",
          "exclude",
          "listeners",
          "listener",
          "groups",
          "run",
          "define",
          "dependencies",
          "group");

  /** The {@code xml*} methods below get no attributes only for an end tag. */
  private static final String START_TAG_ATTRIBUTES = "a start tag carries its attributes";

  private @Nullable XmlSuite m_currentSuite;
  private @Nullable XmlTest m_currentTest;
  private @Nullable XmlDefine m_currentDefine;
  private @Nullable XmlRun m_currentRun;
  private @Nullable List<XmlClass> m_currentClasses;
  private int m_currentTestIndex = 0;
  private int m_currentClassIndex = 0;
  private int m_currentIncludeIndex = 0;
  private @Nullable List<XmlPackage> m_currentPackages;
  private @Nullable XmlPackage m_currentPackage;
  private final List<XmlSuite> m_suites = new ArrayList<>();
  private @Nullable XmlGroups m_currentGroups;
  private @Nullable Map<String, String> m_currentTestParameters;
  private @Nullable Map<String, String> m_currentSuiteParameters;
  private @Nullable Map<String, String> m_currentClassParameters;
  private @Nullable Include m_currentInclude;

  static byte[] readUrl(URL url, boolean followRedirect) throws IOException {
    requireSecured(url);
    URLConnection connection = url.openConnection();
    configureConnection(connection);
    // A jar in the cache stays open, and Windows cannot delete it.
    connection.setUseCaches(false);
    if (!(connection instanceof HttpURLConnection)) {
      try (InputStream input = connection.getInputStream()) {
        return input.readAllBytes();
      }
    }

    HttpURLConnection httpConnection = (HttpURLConnection) connection;
    httpConnection.setInstanceFollowRedirects(false);
    try {
      int status = httpConnection.getResponseCode();
      if (followRedirect
          && (status == HttpURLConnection.HTTP_MOVED_TEMP
              || status == HttpURLConnection.HTTP_MOVED_PERM
              || status == HttpURLConnection.HTTP_SEE_OTHER)) {
        return readUrl(redirectTarget(url, httpConnection.getHeaderField("Location")), false);
      }
      try (InputStream input = httpConnection.getInputStream()) {
        return input.readAllBytes();
      }
    } finally {
      httpConnection.disconnect();
    }
  }

  private static URL redirectTarget(URL url, @Nullable String location) throws IOException {
    if (location == null || location.isEmpty()) {
      throw new IOException("The redirect of " + url + " has no location");
    }
    URL target;
    try {
      target = url.toURI().resolve(location).toURL();
    } catch (URISyntaxException | MalformedURLException | IllegalArgumentException e) {
      throw new IOException("The redirect of " + url + " is not a URL: " + location, e);
    }
    if (RuntimeBehavior.useSecuredUrlForDtd() && !"https".equals(target.getProtocol())) {
      throw new TestNGException(RuntimeBehavior.unsecuredUrlDocumentation());
    }
    return target;
  }

  static void configureConnection(URLConnection connection) {
    connection.setConnectTimeout(DTD_CONNECTION_TIMEOUT_MILLIS);
    connection.setReadTimeout(DTD_CONNECTION_TIMEOUT_MILLIS);
  }

  enum Location {
    SUITE,
    TEST,
    CLASS,
    INCLUDE,
    EXCLUDE
  }

  // A Deque, not a Stack. The two iterate in opposite orders. This code only pushes, pops and
  // peeks, so the order does not matter.
  private final Deque<Location> m_locations = new ArrayDeque<>();
  private boolean isSuiteFileTag = false;

  private @Nullable XmlClass m_currentClass;
  private @Nullable ArrayList<XmlInclude> m_currentIncludedMethods;
  private @Nullable List<String> m_currentExcludedMethods;
  private @Nullable ArrayList<XmlMethodSelector> m_currentSelectors;
  private @Nullable XmlMethodSelector m_currentSelector;
  private @Nullable String m_currentLanguage;
  private @Nullable String m_currentExpression;
  private final List<String> m_suiteFiles = new ArrayList<>();
  private boolean m_enabledTest;
  private @Nullable List<String> m_listeners;

  private final String m_fileName;
  private final boolean m_loadClasses;
  private boolean m_doctypeDeclared = false;

  /**
   * Whether the parser has the bundled schema. {@code XMLParser} decides this before the parse
   * starts, and only for a suite that declares no doctype.
   *
   * <p>The handler reports errors only when there is a grammar. Without one, a validating parser
   * only reports that it found no grammar. That would turn the advice to declare a schema into a
   * failure.
   */
  private boolean m_schemaValidated = false;

  /**
   * Whether the handler has read the root element. The advice to declare a grammar is decided on
   * the root element only. A schema declaration on a nested element does not count.
   */
  private boolean m_rootInspected = false;

  /**
   * Read once for each handler, not for each error. So a suite with many errors does not read the
   * system property again, and log the "unknown value" warning again, for each error.
   */
  private final XmlValidationMode m_validationMode = XmlValidationMode.current();

  /**
   * Creates a handler for one suite file.
   *
   * @param fileName the name of the suite file. The suite and the log messages use it.
   * @param loadClasses whether to load the classes that the file names
   */
  public TestNGContentHandler(String fileName, boolean loadClasses) {
    m_fileName = fileName;
    m_loadClasses = loadClasses;
  }

  /**
   * Records that the document declares a doctype, from any source of grammar.
   *
   * <p>{@link #resolveEntity} is not enough. The parser calls it for an <em>external</em> subset,
   * and for an external entity when the document uses it. A suite whose doctype has only an
   * internal subset, such as {@code <!DOCTYPE suite [ <!ENTITY ...> ]>}, may never reach it. {@code
   * startDTD} covers both kinds of doctype, and the parser calls it before any content. A document
   * with no doctype does not reach it, so its "no grammar found" errors stay hidden.
   *
   * <p>The two methods overlap on purpose. SAX does not require the lexical handler. On a parser
   * that refuses it, {@code resolveEntity} still finds the external case.
   */
  @Override
  public void startDTD(String name, String publicId, String systemId) {
    m_doctypeDeclared = true;
  }

  @Override
  public void endDTD() {}

  @Override
  public void startEntity(String name) {}

  @Override
  public void endEntity(String name) {}

  @Override
  public void startCDATA() {}

  @Override
  public void endCDATA() {}

  @Override
  public void comment(char[] ch, int start, int length) {}

  @Override
  public InputSource resolveEntity(String publicId, String systemId)
      throws SAXException, IOException {

    // A request to resolve an entity proves that the document declares a doctype. startDTD
    // reports the same when the lexical handler is registered. XMLParser also reports it before
    // the parse, when it reads a suite with validation on. See XMLParser#registerLexicalHandler.
    m_doctypeDeclared = true;

    URL url = toUrl(systemId);
    if (url != null && !TestNGURLs.isDTDDomainInternallyKnownToTestNG(url)) {
      // Before isMissingFile, which looks for the file and so contacts the server.
      requireSecured(url);
      if (!isMissingFile(url)) {
        return loadDtd(url);
      }
    }

    InputStream stream = loadDtdUsingClassLoader();
    if (stream != null) {
      // Buffer the classpath DTD so this resolver, rather than SAX, owns and closes the stream.
      try (InputStream input = stream) {
        return new InputSource(new ByteArrayInputStream(input.readAllBytes()));
      }
    }
    // The DTD is not on the classpath, so this code fetches it from the TestNG site over https.
    String msg =
        "couldn't find in classpath "
            + systemId
            + "\n"
            + "Fetching it from "
            + Parser.HTTPS_TESTNG_DTD_URL;
    Logger.getLogger(TestNGContentHandler.class).warn(msg);
    // SLF4J drops the message when no provider is on the class path, so print it too.
    System.out.println("WARNING: " + msg);
    return loadDtd(URI.create(Parser.HTTPS_TESTNG_DTD_URL).toURL());
  }

  /**
   * Returns the URL of a system id, or null when it is not one, such as {@code C:\suite.dtd} on
   * Linux, or when it is a {@code file:} URL without a correct path. The XML parser has already
   * made a relative system id absolute and escaped its spaces. On Windows, it has also made a
   * {@code file:} URL of a path.
   */
  private static @Nullable URL toUrl(@Nullable String systemId) {
    if (systemId == null) {
      return null;
    }
    try {
      URL url = new URI(systemId.trim()).toURL();
      if (isFile(url)) {
        UrlUtils.toPath(url);
      }
      return url;
    } catch (URISyntaxException
        | MalformedURLException
        | IllegalArgumentException
        | UnhandledIOException e) {
      return null;
    }
  }

  private static void requireSecured(URL url) {
    if (RuntimeBehavior.useSecuredUrlForDtd() && !isSecured(url)) {
      throw new TestNGException(RuntimeBehavior.unsecuredUrlDocumentation());
    }
  }

  /**
   * Tells whether TestNG can read the URL without the {@value
   * RuntimeBehavior#TESTNG_USE_UNSECURED_URL} option. Does not access the URL.
   */
  private static boolean isSecured(URL url) {
    if (isFile(url)) {
      // On Windows, file://server/share/suite.dtd is a file on another computer. To open it,
      // Windows sends the credentials of the user to the server. Do not test the host of the URL:
      // file:////server/share/suite.dtd has none.
      return !UrlUtils.toPath(url).toString().startsWith("\\\\");
    }
    if ("jar".equals(url.getProtocol())) {
      // The file of jar:http://server/a.jar!/suite.dtd is the URL of the archive and the entry. The
      // JDK splits them at the first "!/". The name of the entry can be an incorrect file name. The
      // URL of the archive can have a query, which getPath() does not return.
      String file = url.getFile();
      URL archive = toUrl(file.substring(0, file.indexOf("!/")));
      return archive != null && isSecured(archive);
    }
    return "https".equals(url.getProtocol());
  }

  private static boolean isFile(URL url) {
    return "file".equals(url.getProtocol());
  }

  private static boolean isMissingFile(URL url) {
    return isFile(url) && !Files.isRegularFile(UrlUtils.toPath(url));
  }

  private InputSource loadDtd(URL url) throws IOException {
    InputStream stream = getClass().getResourceAsStream(url.getPath());
    if (stream == null) {
      String msg =
          "Failed to read [%s] from CLASSPATH. Attempting to read from [%s]."
              .formatted(url.getPath(), url);
      Logger.getLogger(getClass()).warn(msg);
      // Buffer the remote DTD so this resolver owns and closes every connection stream.
      return new InputSource(new ByteArrayInputStream(readUrl(url, true)));
    }
    // Buffer the classpath DTD so this resolver, rather than SAX, owns and closes the stream.
    try (InputStream input = stream) {
      return new InputSource(new ByteArrayInputStream(input.readAllBytes()));
    }
  }

  private InputStream loadDtdUsingClassLoader() {
    InputStream is = getClass().getClassLoader().getResourceAsStream(Parser.TESTNG_DTD);
    if (is != null) {
      return is;
    }
    return Thread.currentThread().getContextClassLoader().getResourceAsStream(Parser.TESTNG_DTD);
  }

  // Each m_currentXxx field is set at the start tag of its element, so it is not null inside that
  // element. A null means that a tag is outside the element it belongs in. The accessors below
  // throw with a message that names the element, instead of a bare NullPointerException.
  private XmlSuite currentSuite() {
    return Objects.requireNonNull(m_currentSuite, "no <suite> is being parsed");
  }

  private XmlTest currentTest() {
    return Objects.requireNonNull(m_currentTest, "no <test> is being parsed");
  }

  private XmlClass currentClass() {
    return Objects.requireNonNull(m_currentClass, "no <class> is being parsed");
  }

  private XmlGroups currentGroups() {
    return Objects.requireNonNull(m_currentGroups, "no <groups> is being parsed");
  }

  private XmlMethodSelector currentSelector() {
    return Objects.requireNonNull(m_currentSelector, "no <method-selector> is being parsed");
  }

  private List<XmlMethodSelector> currentSelectors() {
    return Objects.requireNonNull(m_currentSelectors, "no <method-selectors> is being parsed");
  }

  private Include currentInclude() {
    return Objects.requireNonNull(m_currentInclude, "no <include> is being parsed");
  }

  private Map<String, String> currentSuiteParameters() {
    return Objects.requireNonNull(m_currentSuiteParameters, "no <suite> is being parsed");
  }

  private Map<String, String> currentTestParameters() {
    return Objects.requireNonNull(m_currentTestParameters, "no <test> is being parsed");
  }

  private Map<String, String> currentClassParameters() {
    return Objects.requireNonNull(m_currentClassParameters, "no <class> is being parsed");
  }

  /** Handles the start and the end tag of {@code <suite-file>}. */
  private void xmlSuiteFile(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      String path = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES).getValue("path");
      pushLocation(Location.SUITE);
      m_suiteFiles.add(path);
      isSuiteFileTag = true;
    } else {
      currentSuite().setSuiteFiles(m_suiteFiles);
      popLocation();
      isSuiteFileTag = false;
    }
  }

  /** Handles the start and the end tag of {@code <suite>}. */
  private void xmlSuite(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      pushLocation(Location.SUITE);
      Attributes attributes = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES);
      String name = attributes.getValue("name");
      if (isStringBlank(name)) {
        throw new TestNGException("The <suite> tag must define the name attribute");
      }
      XmlSuite suite = new XmlSuite();
      m_currentSuite = suite;
      suite.setFileName(m_fileName);
      suite.setName(name);
      m_currentSuiteParameters = new HashMap<>();

      String verbose = attributes.getValue("verbose");
      if (null != verbose) {
        suite.setVerbose(Integer.parseInt(verbose));
      }
      String jUnit = attributes.getValue("junit");
      if (null != jUnit) {
        warnSinceJUnitDetected();
      }
      String parallel = attributes.getValue("parallel");
      if (parallel != null) {
        XmlSuite.ParallelMode mode = XmlSuite.ParallelMode.getValidParallel(parallel);
        if (mode != null) {
          suite.setParallel(mode);
        } else {
          Utils.log(
              "Parser",
              1,
              "[WARN] Unknown value of attribute 'parallel' at suite level: '" + parallel + "'.");
        }
      }
      String parentModule = attributes.getValue("parent-module");
      if (parentModule != null) {
        suite.setParentModule(parentModule);
      }
      String guiceStage = attributes.getValue("guice-stage");
      if (guiceStage != null) {
        suite.setGuiceStage(guiceStage);
      }
      XmlSuite.FailurePolicy configFailurePolicy =
          XmlSuite.FailurePolicy.getValidPolicy(attributes.getValue("configfailurepolicy"));
      if (null != configFailurePolicy) {
        suite.setConfigFailurePolicy(configFailurePolicy);
      }
      String groupByInstances = attributes.getValue("group-by-instances");
      if (groupByInstances != null) {
        suite.setGroupByInstances(Boolean.parseBoolean(groupByInstances));
      }
      String lazyFactory = attributes.getValue("lazy-factory");
      if (lazyFactory != null) {
        suite.setLazyFactory(Boolean.parseBoolean(lazyFactory));
      }
      String skip = attributes.getValue("skipfailedinvocationcounts");
      if (skip != null) {
        suite.setSkipFailedInvocationCounts(Boolean.parseBoolean(skip));
      }
      String threadCount = attributes.getValue("thread-count");
      if (null != threadCount) {
        suite.setThreadCount(Integer.parseInt(threadCount));
      }
      String dataProviderThreadCount = attributes.getValue("data-provider-thread-count");
      if (null != dataProviderThreadCount) {
        suite.setDataProviderThreadCount(Integer.parseInt(dataProviderThreadCount));
      }

      String shareThreadPoolForDataProviders =
          attributes.getValue("share-thread-pool-for-data-providers");
      Optional.ofNullable(shareThreadPoolForDataProviders)
          .ifPresent(
              it ->
                  suite.setShareThreadPoolForDataProviders(
                      Boolean.parseBoolean(shareThreadPoolForDataProviders)));

      String useGlobalThreadPool = attributes.getValue("use-global-thread-pool");
      Optional.ofNullable(useGlobalThreadPool)
          .ifPresent(
              it -> suite.shouldUseGlobalThreadPool(Boolean.parseBoolean(useGlobalThreadPool)));

      String timeOut = attributes.getValue("time-out");
      if (null != timeOut) {
        suite.setTimeOut(timeOut);
      }
      String objectFactory = attributes.getValue("object-factory");
      if (null != objectFactory && m_loadClasses) {
        try {
          suite.setObjectFactoryClass(
              (Class<? extends ITestObjectFactory>) Class.forName(objectFactory));
        } catch (Exception e) {
          Utils.log(
              "Parser",
              1,
              "[ERROR] Unable to create custom object factory '" + objectFactory + "' :" + e);
        }
      }
      String preserveOrder = attributes.getValue("preserve-order");
      if (preserveOrder != null) {
        suite.setPreserveOrder(Boolean.valueOf(preserveOrder));
      }
      String allowReturnValues = attributes.getValue("allow-return-values");
      if (allowReturnValues != null) {
        suite.setAllowReturnValues(Boolean.valueOf(allowReturnValues));
      }
    } else {
      XmlSuite suite = currentSuite();
      suite.setParameters(currentSuiteParameters());
      m_suites.add(suite);
      m_currentSuiteParameters = null;
      popLocation();
    }
  }

  /** Handles the start and the end tag of {@code <define>}. */
  private void xmlDefine(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      String name = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES).getValue("name");
      XmlDefine define = new XmlDefine();
      define.setName(name);
      m_currentDefine = define;
    } else {
      // This code expects a <define> tag inside <groups>.
      currentGroups()
          .addDefine(Objects.requireNonNull(m_currentDefine, "no <define> is being parsed"));
      m_currentDefine = null;
    }
  }

  /** Handles the start and the end tag of {@code <script>}. */
  private void xmlScript(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      m_currentLanguage =
          Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES).getValue("language");
      m_currentExpression = "";
    } else {
      XmlScript script = new XmlScript();
      script.setExpression(
          Objects.requireNonNull(m_currentExpression, "no <script> is being parsed"));
      script.setLanguage(m_currentLanguage);
      currentSelector().setScript(script);
      if (m_locations.peek() == Location.TEST) {
        currentTest().setScript(script);
      }
      m_currentLanguage = null;
      m_currentExpression = null;
    }
  }

  /** Handles the start and the end tag of {@code <test>}. */
  private void xmlTest(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      XmlTest test = new XmlTest(currentSuite(), m_currentTestIndex++);
      m_currentTest = test;
      pushLocation(Location.TEST);
      m_currentTestParameters = new HashMap<>();
      Attributes attributes = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES);
      final String testName = attributes.getValue("name");
      if (isStringBlank(testName)) {
        throw new TestNGException("The <test> tag must define the name attribute");
      }
      test.setName(testName);
      String verbose = attributes.getValue("verbose");
      if (null != verbose) {
        test.setVerbose(Integer.parseInt(verbose));
      }
      String jUnit = attributes.getValue("junit");
      if (null != jUnit) {
        warnSinceJUnitDetected();
      }
      String skip = attributes.getValue("skipfailedinvocationcounts");
      if (skip != null) {
        test.setSkipFailedInvocationCounts(Boolean.parseBoolean(skip));
      }
      String groupByInstances = attributes.getValue("group-by-instances");
      if (groupByInstances != null) {
        test.setGroupByInstances(Boolean.parseBoolean(groupByInstances));
      }
      String preserveOrder = attributes.getValue("preserve-order");
      if (preserveOrder != null) {
        test.setPreserveOrder(Boolean.valueOf(preserveOrder));
      }
      String parallel = attributes.getValue("parallel");
      if (parallel != null) {
        XmlSuite.ParallelMode mode = XmlSuite.ParallelMode.getValidParallel(parallel);
        if (mode != null) {
          test.setParallel(mode);
        } else {
          Utils.log(
              "Parser",
              1,
              "[WARN] Unknown value of attribute 'parallel' for test '"
                  + m_currentTest.getName()
                  + "': '"
                  + parallel
                  + "'");
        }
      }
      String threadCount = attributes.getValue("thread-count");
      if (null != threadCount) {
        test.setThreadCount(Integer.parseInt(threadCount));
      }
      String timeOut = attributes.getValue("time-out");
      if (null != timeOut) {
        test.setTimeOut(Long.parseLong(timeOut));
      }
      m_enabledTest = true;
      String enabledTestString = attributes.getValue("enabled");
      if (null != enabledTestString) {
        m_enabledTest = Boolean.parseBoolean(enabledTestString);
      }
    } else {
      XmlTest test = currentTest();
      if (null != m_currentTestParameters && !m_currentTestParameters.isEmpty()) {
        test.setParameters(m_currentTestParameters);
      }
      if (null != m_currentClasses) {
        test.setXmlClasses(m_currentClasses);
      }
      m_currentClasses = null;
      m_currentTest = null;
      m_currentTestParameters = null;
      popLocation();
      if (!m_enabledTest) {
        List<XmlTest> tests = currentSuite().getTests();
        tests.remove(tests.size() - 1);
      }
    }
  }

  /**
   * Handles {@code <classes>}. The start tag starts a new list of classes. The end tag gives the
   * list to the current {@code <test>}.
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlClasses(boolean start) {
    if (start) {
      m_currentClasses = new ArrayList<>();
      m_currentClassIndex = 0;
    } else {
      currentTest()
          .setXmlClasses(Objects.requireNonNull(m_currentClasses, "no <classes> is being parsed"));
      m_currentClasses = null;
    }
  }

  /**
   * Handles {@code <listeners>}. The start tag starts a new list of listeners. The end tag gives
   * the list to the current {@code <suite>}.
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlListeners(boolean start) {
    if (start) {
      m_listeners = new ArrayList<>();
    } else {
      if (null != m_listeners) {
        currentSuite().setListeners(m_listeners);
        m_listeners = null;
      }
    }
  }

  /**
   * Handles {@code <listener>}. The start tag adds its {@code class-name} to the current list of
   * listeners. The end tag does nothing.
   *
   * @param start true for the start tag, false for the end tag
   * @param attributes the attributes of the tag
   */
  public void xmlListener(boolean start, Attributes attributes) {
    if (start) {
      String listener = attributes.getValue("class-name");
      Objects.requireNonNull(m_listeners, "no <listeners> is being parsed").add(listener);
    }
  }

  /**
   * Handles {@code <packages>}. The start tag starts a new list of packages. The end tag looks at
   * the innermost {@code <suite>}, {@code <suite-file>}, {@code <test>}, {@code <class>}, {@code
   * <include>} or {@code <exclude>} tag around it. For {@code <test>}, the list goes to the test.
   * For {@code <suite>} or {@code <suite-file>}, it goes to the suite. For the other tags, it
   * throws (GITHUB-3880).
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlPackages(boolean start) {
    if (start) {
      m_currentPackages = new ArrayList<>();
    } else {
      if (null != m_currentPackages) {
        Location location = m_locations.peek();
        switch (location) {
          case TEST:
            currentTest().setXmlPackages(m_currentPackages);
            break;
          case SUITE:
            currentSuite().setXmlPackages(m_currentPackages);
            break;
          case CLASS:
            throw new UnsupportedOperationException("CLASS");
          default:
            throw new AssertionError("Unexpected value: " + location);
        }
      }

      m_currentPackages = null;
      m_currentPackage = null;
    }
  }

  /**
   * Handles {@code <method-selectors>}. The start tag starts a new list of selectors. The end tag
   * looks at the innermost {@code <suite>}, {@code <suite-file>}, {@code <test>}, {@code <class>},
   * {@code <include>} or {@code <exclude>} tag around it. When that tag is {@code <test>}, the list
   * goes to the test. Otherwise it goes to the suite (GITHUB-3880).
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlMethodSelectors(boolean start) {
    if (start) {
      m_currentSelectors = new ArrayList<>();
      return;
    }
    List<XmlMethodSelector> selectors = currentSelectors();
    if (m_locations.peek() == Location.TEST) {
      currentTest().setMethodSelectors(selectors);
    } else {
      currentSuite().setMethodSelectors(selectors);
    }

    m_currentSelectors = null;
  }

  /**
   * Handles {@code <selector-class>}. The start tag sets the name and the priority of the current
   * method selector. Without a {@code priority} attribute, the priority is {@link
   * XmlMethodSelector#DEFAULT_PRIORITY}. The end tag does nothing.
   *
   * @param start true for the start tag, false for the end tag
   * @param startAttributes the attributes of the start tag, or {@code null} for the end tag
   */
  public void xmlSelectorClass(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      Attributes attributes = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES);
      XmlMethodSelector selector = currentSelector();
      selector.setName(attributes.getValue("name"));
      String priority = attributes.getValue("priority");
      selector.setPriority(
          priority == null ? XmlMethodSelector.DEFAULT_PRIORITY : Integer.parseInt(priority));
    }
  }

  /**
   * Handles {@code <method-selector>}. The start tag creates a new selector. The end tag adds it to
   * the current list of selectors.
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlMethodSelector(boolean start) {
    if (start) {
      m_currentSelector = new XmlMethodSelector();
    } else {
      currentSelectors().add(currentSelector());
      m_currentSelector = null;
    }
  }

  private void xmlMethod(boolean start) {
    if (start) {
      m_currentIncludedMethods = new ArrayList<>();
      m_currentExcludedMethods = new ArrayList<>();
      m_currentIncludeIndex = 0;
    } else {
      XmlClass xmlClass = currentClass();
      xmlClass.setIncludedMethods(
          Objects.requireNonNull(m_currentIncludedMethods, "no <methods> is being parsed"));
      xmlClass.setExcludedMethods(
          Objects.requireNonNull(m_currentExcludedMethods, "no <methods> is being parsed"));
      m_currentIncludedMethods = null;
      m_currentExcludedMethods = null;
    }
  }

  /**
   * Handles {@code <run>}. The start tag creates a new run. The end tag gives it to the current
   * {@code <groups>}.
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlRun(boolean start) {
    if (start) {
      m_currentRun = new XmlRun();
    } else {
      // This code expects a <run> tag inside <groups>.
      currentGroups().setRun(Objects.requireNonNull(m_currentRun, "no <run> is being parsed"));
      m_currentRun = null;
    }
  }

  /**
   * Handles {@code <group>} inside {@code <dependencies>}. The start tag adds the group and its
   * {@code depends-on} value to the current {@code <test>}. The end tag does nothing. Inside the
   * {@code <groups>} of a {@code <suite>}, there is no current test, and the parse fails
   * (GITHUB-3878).
   *
   * @param start true for the start tag, false for the end tag
   * @param attributes the attributes of the tag
   */
  public void xmlGroup(boolean start, Attributes attributes) {
    if (start) {
      currentTest()
          .addXmlDependencyGroup(attributes.getValue("name"), attributes.getValue("depends-on"));
    }
  }

  /**
   * Handles {@code <groups>}. The start tag creates new groups. The end tag gives them to the
   * current {@code <test>}, or to the {@code <suite>} when the tag is not inside a test.
   *
   * @param start true for the start tag, false for the end tag
   */
  public void xmlGroups(boolean start) {
    if (start) {
      m_currentGroups = new XmlGroups();
    } else {
      XmlGroups groups = currentGroups();
      if (m_currentTest == null) {
        currentSuite().setGroups(groups);
      } else {
        currentTest().setGroups(groups);
      }

      m_currentGroups = null;
    }
  }

  /**
   * Handles a start tag. Most tags go to an {@code xml*} method, such as {@code xmlSuite()}, that
   * handles both the start and the end tag. This method handles {@code <class>}, {@code <package>}
   * and {@code <parameter>} itself. On the first element, it also advises declaring a grammar when
   * the file has none.
   */
  @Override
  public void startElement(String uri, String localName, String qName, Attributes attributes) {
    if (!m_rootInspected) {
      m_rootInspected = true;
      warnIfNoGrammarIsDeclared(attributes);
    }
    if (m_currentSuite == null && TAGS_INSIDE_A_SUITE.contains(qName)) {
      throw new TestNGException(
          "The file " + m_fileName + " has a <" + qName + "> tag outside a <suite> element");
    }
    String name = attributes.getValue("name");

    // ppp("START ELEMENT uri:" + uri + " sName:" + localName + " qName:" + qName +
    // " " + attributes);
    if ("suite".equals(qName)) {
      xmlSuite(true, attributes);
    } else if ("suite-file".equals(qName)) {
      xmlSuiteFile(true, attributes);
    } else if ("test".equals(qName)) {
      xmlTest(true, attributes);
    } else if ("script".equals(qName)) {
      xmlScript(true, attributes);
    } else if ("method-selector".equals(qName)) {
      xmlMethodSelector(true);
    } else if ("method-selectors".equals(qName)) {
      xmlMethodSelectors(true);
    } else if ("selector-class".equals(qName)) {
      xmlSelectorClass(true, attributes);
    } else if ("classes".equals(qName)) {
      xmlClasses(true);
    } else if ("packages".equals(qName)) {
      xmlPackages(true);
    } else if ("listeners".equals(qName)) {
      xmlListeners(true);
    } else if ("listener".equals(qName)) {
      xmlListener(true, attributes);
    } else if ("class".equals(qName)) {
      // When m_currentClasses is null, the <class> tag is not inside <classes>. This code skips
      // the start tag. The end tag then fails (GITHUB-3879).
      if (null != m_currentClasses) {
        XmlClass xmlClass = new XmlClass(name, m_currentClassIndex++, m_loadClasses);
        m_currentClass = xmlClass;
        xmlClass.setXmlTest(currentTest());
        m_currentClassParameters = new HashMap<>();
        m_currentClasses.add(xmlClass);
        pushLocation(Location.CLASS);
      }
    } else if ("package".equals(qName)) {
      if (null != m_currentPackages) {
        m_currentPackage = new XmlPackage();
        m_currentPackage.setName(name);
        m_currentPackages.add(m_currentPackage);
      }
    } else if ("define".equals(qName)) {
      xmlDefine(true, attributes);
    } else if ("run".equals(qName)) {
      xmlRun(true);
    } else if ("group".equals(qName)) {
      xmlGroup(true, attributes);
    } else if ("groups".equals(qName)) {
      xmlGroups(true);
    } else if ("methods".equals(qName)) {
      xmlMethod(true);
    } else if ("include".equals(qName)) {
      xmlInclude(true, attributes);
    } else if ("exclude".equals(qName)) {
      xmlExclude(true, attributes);
    } else if ("parameter".equals(qName)) {
      if (isSuiteFileTag) {
        // A <parameter> tag inside a <suite-file> tag is ignored.
        Logger.getLogger(getClass())
            .warn(
                "Ignoring the <parameter> tag because it is specified inside a <suite-file> tag.");
        return;
      }
      String value = expandValue(attributes.getValue("value"));
      Location location = m_locations.peek();
      switch (location) {
        case TEST:
          currentTestParameters().put(name, value);
          break;
        case SUITE:
          currentSuiteParameters().put(name, value);
          break;
        case CLASS:
          currentClassParameters().put(name, value);
          break;
        case INCLUDE:
          currentInclude().parameters.put(name, value);
          break;
        default:
          throw new AssertionError("Unexpected value: " + location);
      }
    }
  }

  private static class Include {
    String name;
    String invocationNumbers;
    String factoryInstances;
    @Nullable String description;
    Map<String, String> parameters = new HashMap<>();

    Include(String name, String numbers, String factoryInstances) {
      this.name = name;
      this.invocationNumbers = numbers;
      this.factoryInstances = factoryInstances;
    }
  }

  private void xmlInclude(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      m_locations.push(Location.INCLUDE);
      Attributes attributes = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES);
      Include current =
          new Include(
              attributes.getValue("name"),
              attributes.getValue("invocation-numbers"),
              attributes.getValue("factory-instances"));
      current.description = attributes.getValue("description");
      m_currentInclude = current;
    } else {
      Include current = currentInclude();
      String name = current.name;
      if (null != m_currentIncludedMethods) {
        String in = current.invocationNumbers;
        XmlInclude include;
        if (!Utils.isStringEmpty(in)) {
          include = new XmlInclude(name, stringToList(in), m_currentIncludeIndex++);
        } else {
          include = new XmlInclude(name, m_currentIncludeIndex++);
        }
        String factoryInstances = current.factoryInstances;
        if (!Utils.isStringEmpty(factoryInstances)) {
          include.addFactoryInstances(stringToList(factoryInstances));
        }
        for (Map.Entry<String, String> entry : current.parameters.entrySet()) {
          include.addParameter(entry.getKey(), entry.getValue());
        }

        include.setDescription(current.description);
        m_currentIncludedMethods.add(include);
      } else if (null != m_currentDefine) {
        m_currentDefine.onElement(name);
      } else if (null != m_currentRun) {
        m_currentRun.onInclude(name);
      } else if (null != m_currentPackage) {
        m_currentPackage.getInclude().add(name);
      }

      popLocation();
      m_currentInclude = null;
    }
  }

  private void xmlExclude(boolean start, @Nullable Attributes startAttributes) {
    if (start) {
      m_locations.push(Location.EXCLUDE);
      String name = Objects.requireNonNull(startAttributes, START_TAG_ATTRIBUTES).getValue("name");
      if (null != m_currentExcludedMethods) {
        m_currentExcludedMethods.add(name);
      } else if (null != m_currentRun) {
        m_currentRun.onExclude(name);
      } else if (null != m_currentPackage) {
        m_currentPackage.getExclude().add(name);
      }
    } else {
      popLocation();
    }
  }

  private void pushLocation(Location l) {
    m_locations.push(l);
  }

  private void popLocation() {
    m_locations.pop();
  }

  private List<Integer> stringToList(String in) {
    List<Integer> result = new ArrayList<>();
    for (String n : Utils.splitOnLiteral(in, " ")) {
      result.add(Integer.parseInt(n));
    }
    return result;
  }

  @Override
  public void endElement(String uri, String localName, String qName) {
    if ("suite".equals(qName)) {
      xmlSuite(false, null);
    } else if ("suite-file".equals(qName)) {
      xmlSuiteFile(false, null);
    } else if ("test".equals(qName)) {
      xmlTest(false, null);
    } else if ("define".equals(qName)) {
      xmlDefine(false, null);
    } else if ("run".equals(qName)) {
      xmlRun(false);
    } else if ("groups".equals(qName)) {
      xmlGroups(false);
    } else if ("methods".equals(qName)) {
      xmlMethod(false);
    } else if ("classes".equals(qName)) {
      xmlClasses(false);
    } else if ("packages".equals(qName)) {
      xmlPackages(false);
    } else if ("class".equals(qName)) {
      currentClass().setParameters(currentClassParameters());
      m_currentClassParameters = null;
      popLocation();
    } else if ("listeners".equals(qName)) {
      xmlListeners(false);
    } else if ("method-selector".equals(qName)) {
      xmlMethodSelector(false);
    } else if ("method-selectors".equals(qName)) {
      xmlMethodSelectors(false);
    } else if ("selector-class".equals(qName)) {
      xmlSelectorClass(false, null);
    } else if ("script".equals(qName)) {
      xmlScript(false, null);
    } else if ("include".equals(qName)) {
      xmlInclude(false, null);
    } else if ("exclude".equals(qName)) {
      xmlExclude(false, null);
    }
  }

  /**
   * Tells the handler whether {@code XMLParser} gave the parser the bundled schema. A suite without
   * a doctype has a grammar only when this is true.
   */
  void setSchemaValidated(boolean schemaValidated) {
    m_schemaValidated = schemaValidated;
  }

  /**
   * Records the doctype that {@code XMLParser} found in the prologue, before the parse began.
   *
   * <p>This is a second source for what {@link #startDTD} reports. SAX does not require the lexical
   * handler. On a parser that refuses it, startDTD does not report a doctype with only an internal
   * subset. {@link #resolveEntity} reports it only for an external entity. Without this call, such
   * a suite can get the advice to declare a grammar, and its validity errors can be dropped. {@code
   * XMLParser} reads the prologue with a reader of its own, whatever the SAX parser supports. It
   * does so only for a suite read with validation on.
   */
  void doctypeDeclared() {
    m_doctypeDeclared = true;
  }

  /**
   * Logs a warning that advises declaring a grammar, when the document has none. It runs once, on
   * the root element.
   *
   * <p>The warning names the schema first, because TestNG recommends it. It also names the doctype,
   * which most existing suite files use and which TestNG still supports.
   */
  private void warnIfNoGrammarIsDeclared(Attributes attributes) {
    if (m_doctypeDeclared || declaresASchema(attributes)) {
      return;
    }
    Logger.getLogger(TestNGContentHandler.class)
        .warn(
            ("It is strongly recommended to declare a schema at the top of the suite file [%s],"
                    + " either xsi:noNamespaceSchemaLocation=\"%s\" on <suite> (recommended) or"
                    + " \"<!DOCTYPE suite SYSTEM \"%s\" >\", otherwise TestNG may fail or not work"
                    + " as expected.")
                .formatted(
                    this.m_fileName, XMLParser.HTTPS_TESTNG_XSD_URL, Parser.HTTPS_TESTNG_DTD_URL));
  }

  /**
   * Tells whether the element declares a schema, with {@code noNamespaceSchemaLocation} or {@code
   * schemaLocation}. It checks the attribute by namespace, and by the names {@code
   * xsi:noNamespaceSchemaLocation} and {@code xsi:schemaLocation}. Namespace awareness is on only
   * when the parser uses the bundled schema. Otherwise only the {@code xsi} prefix is found
   * (GITHUB-3882).
   */
  private static boolean declaresASchema(Attributes attributes) {
    return attributes.getValue(
                XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, "noNamespaceSchemaLocation")
            != null
        || attributes.getValue(XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, "schemaLocation")
            != null
        || attributes.getValue("xsi:noNamespaceSchemaLocation") != null
        || attributes.getValue("xsi:schemaLocation") != null;
  }

  @Override
  public void error(SAXParseException e) throws SAXException {
    if (!m_doctypeDeclared && !m_schemaValidated) {
      // With no grammar, a validating parser only reports that it found no grammar. That would
      // turn the advice to declare a schema into a failure.
      return;
    }
    switch (m_validationMode) {
      case STRICT:
        throw e;
      case WARN:
        Logger.getLogger(TestNGContentHandler.class)
            .warn(
                "The suite file ["
                    + m_fileName
                    + "] does not conform to "
                    + (m_schemaValidated ? XMLParser.TESTNG_XSD : Parser.TESTNG_DTD)
                    + ": "
                    + e.getMessage()
                    + ". Run with [-D"
                    + RuntimeBehavior.XML_VALIDATION_MODE
                    + "=strict] to turn this into a failure.");
        break;
      case OFF:
        break;
    }
  }

  private boolean areWhiteSpaces(char[] ch, int start, int length) {
    for (int i = start; i < start + length; i++) {
      char c = ch[i];
      if (c != '\n' && c != '\t' && c != ' ') {
        return false;
      }
    }

    return true;
  }

  @Override
  public void characters(char[] ch, int start, int length) {
    if (null != m_currentLanguage && !areWhiteSpaces(ch, start, length)) {
      m_currentExpression += new String(ch, start, length);
    }
  }

  /**
   * Returns the suite that the parse built.
   *
   * @return the suite, or {@code null} when the document has no {@code <suite>} element
   */
  public @Nullable XmlSuite getSuite() {
    return m_currentSuite;
  }

  private static String expandValue(String value) {
    StringBuilder result = null;
    int startIndex;
    int endIndex;
    int startPosition = 0;
    String property;
    while ((startIndex = value.indexOf("${", startPosition)) > -1
        && (endIndex = value.indexOf("}", startIndex + 3)) > -1) {
      property = value.substring(startIndex + 2, endIndex);
      if (result == null) {
        result = new StringBuilder(value.substring(startPosition, startIndex));
      } else {
        result.append(value, startPosition, startIndex);
      }
      String propertyValue = System.getProperty(property);
      if (propertyValue == null) {
        propertyValue = System.getenv(property);
      }
      if (propertyValue != null) {
        result.append(propertyValue);
      } else {
        result.append("${");
        result.append(property);
        result.append("}");
      }
      startPosition = startIndex + 3 + property.length();
    }
    if (result != null) {
      result.append(value.substring(startPosition));
      return result.toString();
    } else {
      return value;
    }
  }

  private static void warnSinceJUnitDetected() {
    String msg =
        "Ability to run JUnit tests via TestNG was deprecated in v7.7.0 and is NOW being removed permanently."
            + " If you would like to run a mixture of TestNG and JUnit tests then please take a look at "
            + " https://github.com/junit-team/testng-engine which is now maintained by the JUnit team";
    Logger.getLogger(TestNGContentHandler.class).warn(msg);
    // This message also goes to the error console on purpose, so that the user sees it even when no
    // SLF4J provider is on the class path.
    System.err.println(msg);
  }
}
