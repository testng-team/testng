package org.testng.xml;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.testng.ITestObjectFactory;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.Utils;
import org.testng.log4testng.Logger;
import org.testng.util.Strings;

/** This class describes the tag &lt;suite&gt; in testng.xml. */
public class XmlSuite implements Cloneable {
  /** Parallel modes. */
  public enum ParallelMode {
    TESTS("tests", false),
    METHODS("methods"),
    CLASSES("classes"),
    INSTANCES("instances"),
    NONE("none", false);

    private final String name;
    private final boolean isParallel;

    ParallelMode(String name) {
      this(name, true);
    }

    ParallelMode(String name, boolean isParallel) {
      this.name = name;
      this.isParallel = isParallel;
    }

    private static void warnUser(String value, ParallelMode mode) {
      Utils.log(
          XmlSuite.class.getSimpleName(),
          1,
          "[WARN] 'parallel' value '"
              + value
              + "' is no longer valid, defaulting to '"
              + mode
              + "'.");
    }

    public static XmlSuite.ParallelMode getValidParallel(String parallel) {
      if (parallel == null) {
        return ParallelMode.NONE;
      }
      try {
        return ParallelMode.valueOf(parallel.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
        if ("true".equalsIgnoreCase(parallel)) {
          warnUser("true", METHODS);
          return ParallelMode.METHODS;
        }
        if ("false".equalsIgnoreCase(parallel)) {
          warnUser("false", NONE);
          return ParallelMode.NONE;
        }
        return ParallelMode.NONE;
      }
    }

    public boolean isParallel() {
      return isParallel;
    }

    @Override
    public String toString() {
      return name;
    }
  }

  /**
   * Decides what happens to the configuration methods that would have run after one of them has
   * already failed, and hence to the test methods they were setting up.
   *
   * <p>What each policy does depends on the level of the configuration method that failed:
   *
   * <table border="1">
   *   <caption>Fate of a test method whose setup failed</caption>
   *   <tr><th>Failing method</th><th>{@link #SKIP}</th><th>{@link #CONTINUE}</th></tr>
   *   <tr><td>&#64;BeforeSuite</td><td>skipped</td><td>skipped</td></tr>
   *   <tr><td>&#64;BeforeTest</td><td>skipped</td><td><b>runs</b></td></tr>
   *   <tr><td>&#64;BeforeClass</td><td>skipped</td><td>skipped</td></tr>
   *   <tr><td>&#64;BeforeMethod</td><td>skipped</td><td>skipped</td></tr>
   * </table>
   *
   * <p>The failure itself is always reported, so neither policy turns a broken setup into a green
   * run. A &#64;BeforeSuite failure stops the suite whatever the policy says.
   */
  public enum FailurePolicy {
    /**
     * Once a configuration method has failed, stop attempting the remaining ones for the whole
     * class (and, for a &#64;BeforeTest failure, for every class of the same {@code <test>}).
     */
    SKIP("skip"),
    /**
     * Keep attempting a configuration method that has already failed, invalidating only the
     * narrowest scope the failure belongs to: the failing instance for &#64;BeforeClass, the
     * failing test-method invocation for &#64;BeforeMethod. Sibling instances and sibling test
     * methods still get their configuration methods invoked, and a &#64;BeforeTest failure
     * invalidates no instance at all, so the test methods of that {@code <test>} run.
     */
    CONTINUE("continue");

    private final String name;

    FailurePolicy(String name) {
      this.name = name;
    }

    public static @Nullable FailurePolicy getValidPolicy(@Nullable String policy) {
      if (policy == null) {
        return null;
      }
      try {
        return XmlSuite.FailurePolicy.valueOf(policy.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
        return null;
      }
    }

    @Override
    public String toString() {
      return name;
    }
  }

  /** Never assigned; {@link #getTest()} has always returned null. */
  private @Nullable String m_test;

  /** The default suite name TODO CQ is this OK as a default name. */
  private static final String DEFAULT_SUITE_NAME = "Default Suite";

  /** The suite name (defaults to DEFAULT_SUITE_NAME). */
  private String m_name = DEFAULT_SUITE_NAME;

  /** The suite verbose flag (0 to 10). */
  public static final Integer DEFAULT_VERBOSE = 1;

  private @Nullable Integer m_verbose;

  public static final ParallelMode DEFAULT_PARALLEL = ParallelMode.NONE;
  private ParallelMode m_parallel = DEFAULT_PARALLEL;

  private String m_parentModule = "";
  private String m_guiceStage = "";

  /** Represents a unique id for this suite. Can be used for uniquely identifying the xml suite. */
  public final UUID SUITE_ID = UUID.randomUUID();

  /** Whether to SKIP or CONTINUE to re-attempt failed configuration methods. */
  public static final FailurePolicy DEFAULT_CONFIG_FAILURE_POLICY = FailurePolicy.SKIP;

  private FailurePolicy m_configFailurePolicy = DEFAULT_CONFIG_FAILURE_POLICY;

  /** Mixed mode flag. */
  public static final Boolean DEFAULT_MIXED = Boolean.FALSE;

  public static final Boolean DEFAULT_SKIP_FAILED_INVOCATION_COUNTS = Boolean.FALSE;
  private Boolean m_skipFailedInvocationCounts = DEFAULT_SKIP_FAILED_INVOCATION_COUNTS;

  public static final Boolean DEFAULT_SHARE_THREAD_POOL_FOR_DATA_PROVIDERS = Boolean.FALSE;
  private boolean shareThreadPoolForDataProviders = DEFAULT_SHARE_THREAD_POOL_FOR_DATA_PROVIDERS;

  public static final Boolean DEFAULT_SHARE_THREAD_POOL = Boolean.FALSE;
  private boolean useGlobalThreadPool = DEFAULT_SHARE_THREAD_POOL;

  /** The thread count. */
  public static final Integer DEFAULT_THREAD_COUNT = 5;

  private int m_threadCount = DEFAULT_THREAD_COUNT;

  /** Thread count for the data provider pool. */
  public static final Integer DEFAULT_DATA_PROVIDER_THREAD_COUNT = 10;

  private int m_dataProviderThreadCount = DEFAULT_DATA_PROVIDER_THREAD_COUNT;

  /** By default, a method failing will cause all instances of that class to skip. */
  public static final Boolean DEFAULT_GROUP_BY_INSTANCES = false;

  private Boolean m_groupByInstances = DEFAULT_GROUP_BY_INSTANCES;

  /**
   * Whether {@code @Factory} produced instances are created lazily. {@code null} means "unset at
   * the suite level" so the {@link org.testng.TestNG} configuration decides (default eager).
   */
  private @Nullable Boolean m_lazyFactory;

  public static final Boolean DEFAULT_ALLOW_RETURN_VALUES = Boolean.FALSE;
  private Boolean m_allowReturnValues = DEFAULT_ALLOW_RETURN_VALUES;

  /** The packages containing test classes. */
  private List<XmlPackage> m_xmlPackages = new ArrayList<>();

  /** Suite level method selectors. */
  private List<XmlMethodSelector> m_methodSelectors = new ArrayList<>();

  /** Tests in suite. */
  private List<XmlTest> m_tests = new ArrayList<>();

  /** Suite level parameters. */
  private Map<String, String> m_parameters = new HashMap<>();

  /** Name of the XML file. */
  private @Nullable String m_fileName;

  /** Time out for methods/tests. */
  private @Nullable String m_timeOut;

  /** List of child XML suites specified using <suite-file> tags. */
  private final List<XmlSuite> m_childSuites = new ArrayList<>();

  /** Parent XML suite if this suite was specified in another suite using <suite-file> tag. */
  private @Nullable XmlSuite m_parentSuite;

  private List<String> m_suiteFiles = new ArrayList<>();

  private @Nullable Class<? extends ITestObjectFactory> m_objectFactoryClass;

  private List<String> m_listeners = new ArrayList<>();

  public static final Boolean DEFAULT_PRESERVE_ORDER = Boolean.TRUE;
  private Boolean m_preserveOrder = DEFAULT_PRESERVE_ORDER;

  private @Nullable XmlMethodSelectors m_xmlMethodSelectors;
  private boolean parsed = false;

  public void setParsed(boolean parsed) {
    this.parsed = parsed;
  }

  /** @return - <code>true</code> if the current {@link XmlSuite} has already been parsed. */
  public boolean isParsed() {
    return parsed;
  }

  /** @return The fileName. */
  public @Nullable String getFileName() {
    return m_fileName;
  }

  /** @param fileName The fileName to set. */
  public void setFileName(@Nullable String fileName) {
    m_fileName = fileName;
  }

  /**
   * Returns the parallel mode.
   *
   * @return The parallel mode.
   */
  public ParallelMode getParallel() {
    return m_parallel;
  }

  public String getParentModule() {
    return m_parentModule;
  }

  public String getGuiceStage() {
    return m_guiceStage;
  }

  public @Nullable Class<? extends ITestObjectFactory> getObjectFactoryClass() {
    return m_objectFactoryClass;
  }

  public void setShareThreadPoolForDataProviders(boolean shareThreadPoolForDataProviders) {
    this.shareThreadPoolForDataProviders = shareThreadPoolForDataProviders;
  }

  public boolean useGlobalThreadPool() {
    return this.useGlobalThreadPool;
  }

  public void shouldUseGlobalThreadPool(boolean flag) {
    this.useGlobalThreadPool = flag;
  }

  public boolean isShareThreadPoolForDataProviders() {
    return shareThreadPoolForDataProviders;
  }

  public void setObjectFactoryClass(
      @Nullable Class<? extends ITestObjectFactory> objectFactoryClass) {
    m_objectFactoryClass = objectFactoryClass;
  }

  /**
   * Sets the parallel mode.
   *
   * @param parallel The parallel mode.
   */
  public void setParallel(@Nullable ParallelMode parallel) {
    m_parallel = parallel == null ? DEFAULT_PARALLEL : parallel;
  }

  public void setParentModule(String parentModule) {
    m_parentModule = parentModule;
  }

  public void setGuiceStage(String guiceStage) {
    m_guiceStage = guiceStage;
  }

  /**
   * Sets whether TestNG keeps attempting configuration methods after one of them has failed once,
   * or skips the remaining ones. See {@link FailurePolicy} for what each value invalidates.
   *
   * @param configFailurePolicy The config failure policy.
   */
  public void setConfigFailurePolicy(FailurePolicy configFailurePolicy) {
    m_configFailurePolicy = configFailurePolicy;
  }

  /**
   * Returns whether TestNG keeps attempting configuration methods after one of them has failed
   * once, or skips the remaining ones. See {@link FailurePolicy} for what each value invalidates.
   *
   * @return The configuration failure policy.
   */
  public FailurePolicy getConfigFailurePolicy() {
    return m_configFailurePolicy;
  }

  /**
   * Returns the verbose.
   *
   * @return The verbose.
   */
  public Integer getVerbose() {
    return m_verbose != null ? m_verbose : RuntimeBehavior.getDefaultVerboseLevel();
  }

  /**
   * Set the verbose.
   *
   * @param verbose The verbose to set.
   */
  public void setVerbose(Integer verbose) {
    m_verbose = verbose;
  }

  /**
   * Returns the name.
   *
   * @return The name.
   */
  public String getName() {
    return m_name;
  }

  /**
   * Sets the name.
   *
   * @param name The name to set.
   */
  public void setName(String name) {
    if (Strings.isNullOrEmpty(name)) {
      throw new IllegalArgumentException("Suite name cannot be null (or) empty.");
    }
    m_name = name;
  }

  /**
   * Returns the test.
   *
   * @return The test.
   */
  public @Nullable String getTest() {
    return m_test;
  }

  /**
   * Returns the tests.
   *
   * @return The tests.
   */
  public List<XmlTest> getTests() {
    return m_tests;
  }

  // For YAML
  public void setTests(List<XmlTest> tests) {
    m_tests = tests;
  }

  /**
   * Returns the method selectors.
   *
   * @return The method selectors.
   */
  public List<XmlMethodSelector> getMethodSelectors() {
    if (m_xmlMethodSelectors != null) {
      return m_xmlMethodSelectors.getMethodSelectors();
    } else {
      // deprecated
      return m_methodSelectors;
    }
  }

  /**
   * Sets the method selectors.
   *
   * @param methodSelectors The method selectors.
   */
  public void setMethodSelectors(List<XmlMethodSelector> methodSelectors) {
    m_methodSelectors = new ArrayList<>(methodSelectors);
  }

  /**
   * Updates the list of parameters that apply to this XML suite. This method should be invoked any
   * time there is a change in the state of this suite that would affect the parameter list.<br>
   * NOTE: Currently being invoked after a parent suite is added or if parameters for this suite are
   * updated.
   */
  private void updateParameters() {
    /*
     * Whatever parameters are set by a user or via XML should be updated
     * using parameters from the parent suite, if it exists. Parameters from this
     * suite override the same named parameters from the parent suite.
     */
    if (m_parentSuite != null) {
      Set<String> keySet = m_parentSuite.getParameters().keySet();
      for (String name : keySet) {
        if (!m_parameters.containsKey(name)) {
          m_parameters.put(name, m_parentSuite.getParameter(name));
        }
      }
    }
  }

  /**
   * Sets parameters.
   *
   * @param parameters The parameters.
   */
  public void setParameters(Map<String, String> parameters) {
    m_parameters = parameters;
    updateParameters();
  }

  /**
   * @return the parameters that apply to tests in this suite.<br>
   *     The set of parameters for a suite is appended with parameters from the parent suite. Also,
   *     parameters from this suite override the same named parameters from the parent suite.
   */
  public Map<String, String> getParameters() {
    return m_parameters;
  }

  /** @return The parameters defined in this suite and all its XmlTests. */
  public Map<String, String> getAllParameters() {
    Map<String, String> result = new HashMap<>();
    result.putAll(m_parameters);

    for (XmlTest test : getTests()) {
      result.putAll(test.getLocalParameters());
    }

    return result;
  }

  /**
   * Returns the parameter defined in this suite only.
   *
   * @param name The parameter name.
   * @return The parameter defined in this suite only, or {@code null} if this suite does not define
   *     it. Unlike {@link XmlTest#getParameter(String)} this does not consult a parent suite.
   */
  public @Nullable String getParameter(String name) {
    return m_parameters.get(name);
  }

  /** @return The threadCount. */
  public int getThreadCount() {
    return m_threadCount;
  }

  /**
   * Set the thread count.
   *
   * @param threadCount The thread count to set.
   */
  public void setThreadCount(int threadCount) {
    m_threadCount = threadCount;
  }

  public Boolean skipFailedInvocationCounts() {
    return m_skipFailedInvocationCounts;
  }

  public void setSkipFailedInvocationCounts(boolean skip) {
    m_skipFailedInvocationCounts = skip;
  }

  /**
   * Sets the XML packages.
   *
   * @param packages The XML packages.
   */
  public void setXmlPackages(List<XmlPackage> packages) {
    m_xmlPackages = new ArrayList<>(packages);
  }

  /**
   * Returns the XML packages.
   *
   * @return The XML packages.
   */
  public List<XmlPackage> getXmlPackages() {
    return m_xmlPackages;
  }

  // For YAML
  public List<XmlPackage> getPackages() {
    return getXmlPackages();
  }

  public void setMethodSelectors(@Nullable XmlMethodSelectors xms) {
    m_xmlMethodSelectors = xms;
  }

  // For YAML
  public void setPackages(List<XmlPackage> packages) {
    setXmlPackages(packages);
  }

  /** @return A String representation of this XML suite. */
  public String toXml() {
    return XmlWeaver.asXml(this);
  }

  /** @return - The list of listener names that are local to the current &lt;suite&gt;. */
  public List<String> getLocalListeners() {
    return m_listeners;
  }

  public void setXmlMethodSelectors(@Nullable XmlMethodSelectors xms) {
    m_xmlMethodSelectors = xms;
  }

  public @Nullable XmlMethodSelectors getXmlMethodSelectors() {
    return m_xmlMethodSelectors;
  }

  /** {@inheritDoc} */
  @Override
  public String toString() {
    StringBuilder result = new StringBuilder("[Suite: \"").append(m_name).append("\" ");

    for (XmlTest t : m_tests) {
      result.append("  ").append(t.toString()).append(' ');
    }

    for (XmlMethodSelector ms : m_methodSelectors) {
      result.append(" methodSelector:").append(ms);
    }

    result.append(']');

    return result.toString();
  }

  /**
   * {@inheritDoc} Note that this is not a full clone: XmlTest children are not cloned by this
   * method.
   */
  @Override
  public Object clone() {
    XmlSuite result = shallowCopy();
    result.setExcludedGroups(getExcludedGroups());
    result.setIncludedGroups(getIncludedGroups());
    result.setGroupByInstances(getGroupByInstances());
    result.setGroups(getGroups());
    result.setMethodSelectors(getXmlMethodSelectors());
    result.setPackages(getPackages());
    result.setParentSuite(getParentSuite());
    result.setPreserveOrder(getPreserveOrder());
    result.setSuiteFiles(getSuiteFiles());
    result.setTests(getTests());
    result.setXmlMethodSelectors(getXmlMethodSelectors());
    return result;
  }

  /**
   * This method returns a shallow cloned version. {@link XmlTest}s are not copied by this method.
   *
   * @return - A shallow copied version of {@link XmlSuite}.
   */
  public XmlSuite shallowCopy() {
    XmlSuite result = new XmlSuite();
    result.setName(getName());
    result.setFileName(getFileName());
    result.setListeners(getListeners());
    result.setParallel(getParallel());
    result.setParentModule(getParentModule());
    result.setGuiceStage(getGuiceStage());
    result.setConfigFailurePolicy(getConfigFailurePolicy());
    result.setThreadCount(getThreadCount());
    result.setDataProviderThreadCount(getDataProviderThreadCount());
    result.setShareThreadPoolForDataProviders(isShareThreadPoolForDataProviders());
    result.shouldUseGlobalThreadPool(useGlobalThreadPool());
    result.setParameters(getParameters());
    result.setVerbose(getVerbose());
    result.setXmlPackages(getXmlPackages());
    result.setMethodSelectors(getMethodSelectors());
    result.setSkipFailedInvocationCounts(skipFailedInvocationCounts());
    result.setObjectFactoryClass(getObjectFactoryClass());
    result.setAllowReturnValues(getAllowReturnValues());
    result.setTimeOut(getTimeOut());
    result.setLazyFactory(getLazyFactory());
    return result;
  }

  /**
   * Sets the timeout.
   *
   * @param timeOut The timeout.
   */
  public void setTimeOut(@Nullable String timeOut) {
    m_timeOut = timeOut;
  }

  /**
   * Returns the timeout.
   *
   * @return The timeout.
   */
  public @Nullable String getTimeOut() {
    return m_timeOut;
  }

  /**
   * Returns the timeout as a long value specifying the default value to be used if no timeout was
   * specified.
   *
   * @param def The default value to be used if no timeout was specified.
   * @return The timeout as a long value specifying the default value to be used if no timeout was
   *     specified.
   */
  public long getTimeOut(long def) {
    long result = def;
    if (m_timeOut != null) {
      result = Long.parseLong(m_timeOut);
    }

    return result;
  }

  /**
   * Sets the suite files.
   *
   * @param files The suite files.
   */
  public void setSuiteFiles(List<String> files) {
    m_suiteFiles = files;
  }

  /**
   * Returns the suite files.
   *
   * @return The suite files.
   */
  public List<String> getSuiteFiles() {
    return m_suiteFiles;
  }

  public void setListeners(List<String> listeners) {
    m_listeners = listeners;
  }

  public List<String> getListeners() {
    return m_listeners;
  }

  public void setDataProviderThreadCount(int count) {
    m_dataProviderThreadCount = count;
  }

  public int getDataProviderThreadCount() {
    String s = RuntimeBehavior.getDefaultDataProviderThreadCount();
    try {
      if (!s.trim().isEmpty()) {
        return Integer.parseInt(s);
      }
    } catch (NumberFormatException nfe) {
      String message = "Parsing System property 'dataproviderthreadcount': " + nfe;
      Logger.getLogger(XmlSuite.class).warn(message);
      // SLF4J drops the message when no provider is on the class path, so print it too.
      System.err.println(message);
    }
    return m_dataProviderThreadCount;
  }

  public void setParentSuite(@Nullable XmlSuite parentSuite) {
    m_parentSuite = parentSuite;
    updateParameters();
  }

  public @Nullable XmlSuite getParentSuite() {
    return m_parentSuite;
  }

  public List<XmlSuite> getChildSuites() {
    return m_childSuites;
  }

  @Override
  public int hashCode() {
    final int prime = 31;
    int result = 1;
    result =
        prime * result + (m_configFailurePolicy == null ? 0 : m_configFailurePolicy.hashCode());
    result = prime * result + m_dataProviderThreadCount;
    result = prime * result + (m_fileName == null ? 0 : m_fileName.hashCode());
    result = prime * result + (m_lazyFactory == null ? 0 : m_lazyFactory.hashCode());
    result = prime * result + (m_listeners == null ? 0 : m_listeners.hashCode());

    result = prime * result + (m_methodSelectors == null ? 0 : m_methodSelectors.hashCode());
    result = prime * result + (m_name == null ? 0 : m_name.hashCode());
    result = prime * result + (m_objectFactoryClass == null ? 0 : m_objectFactoryClass.hashCode());
    result = prime * result + (m_parallel == null ? 0 : m_parallel.hashCode());
    result =
        prime * result
            + (m_skipFailedInvocationCounts == null ? 0 : m_skipFailedInvocationCounts.hashCode());
    result = prime * result + (m_suiteFiles == null ? 0 : m_suiteFiles.hashCode());
    result = prime * result + (m_test == null ? 0 : m_test.hashCode());
    result = prime * result + (m_tests == null ? 0 : m_tests.hashCode());
    result = prime * result + m_threadCount;
    result = prime * result + (m_timeOut == null ? 0 : m_timeOut.hashCode());
    result = prime * result + (m_verbose == null ? 0 : m_verbose.hashCode());
    return prime * result + (m_xmlPackages == null ? 0 : m_xmlPackages.hashCode());
  }

  /** Used to debug equals() bugs. */
  static boolean f() {
    return false;
  }

  @Override
  @SuppressWarnings("EqualsGetClass") // published, subclassable value type; see package-info
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (obj == null) {
      return f();
    }
    if (getClass() != obj.getClass()) {
      return f();
    }
    XmlSuite other = (XmlSuite) obj;
    if (m_configFailurePolicy == null) {
      if (other.m_configFailurePolicy != null) {
        return f();
      }
    } else if (!m_configFailurePolicy.equals(other.m_configFailurePolicy)) {
      return f();
    }
    if (m_dataProviderThreadCount != other.m_dataProviderThreadCount) {
      return f();
    }
    if (m_lazyFactory == null) {
      if (other.m_lazyFactory != null) {
        return f();
      }
    } else if (!m_lazyFactory.equals(other.m_lazyFactory)) {
      return f();
    }
    if (m_listeners == null) {
      if (other.m_listeners != null) {
        return f();
      }
    } else if (!m_listeners.equals(other.m_listeners)) {
      return f();
    }
    if (m_methodSelectors == null) {
      if (other.m_methodSelectors != null) {
        return f();
      }
    } else if (!m_methodSelectors.equals(other.m_methodSelectors)) {
      return f();
    }
    if (m_name == null) {
      if (other.m_name != null) {
        return f();
      }
    } else if (!m_name.equals(other.m_name)) {
      return f();
    }
    if (m_objectFactoryClass == null) {
      if (other.m_objectFactoryClass != null) {
        return f();
      }
    } else if (!m_objectFactoryClass.equals(other.m_objectFactoryClass)) {
      return f();
    }
    if (m_parallel == null) {
      if (other.m_parallel != null) {
        return f();
      }
    } else if (!m_parallel.equals(other.m_parallel)) {
      return f();
    }

    if (m_skipFailedInvocationCounts == null) {
      if (other.m_skipFailedInvocationCounts != null) {
        return f();
      }
    } else if (!m_skipFailedInvocationCounts.equals(other.m_skipFailedInvocationCounts)) {
      return f();
    }
    if (m_suiteFiles == null) {
      if (other.m_suiteFiles != null) {
        return f();
      }
    } else if (!m_suiteFiles.equals(other.m_suiteFiles)) {
      return f();
    }
    if (m_test == null) {
      if (other.m_test != null) {
        return f();
      }
    } else if (!m_test.equals(other.m_test)) {
      return f();
    }
    if (m_tests == null) {
      if (other.m_tests != null) {
        return f();
      }
    } else if (!m_tests.equals(other.m_tests)) {
      return f();
    }
    if (m_threadCount != other.m_threadCount) {
      return f();
    }
    if (m_timeOut == null) {
      if (other.m_timeOut != null) {
        return f();
      }
    } else if (!m_timeOut.equals(other.m_timeOut)) {
      return f();
    }
    if (m_verbose == null) {
      if (other.m_verbose != null) {
        return f();
      }
    } else if (!m_verbose.equals(other.m_verbose)) {
      return f();
    }
    if (m_xmlPackages == null) {
      if (other.m_xmlPackages != null) {
        return f();
      }
    } else if (!m_xmlPackages.equals(other.m_xmlPackages)) {
      return f();
    }
    return true;
  }

  public void setPreserveOrder(Boolean f) {
    m_preserveOrder = f;
  }

  public Boolean getPreserveOrder() {
    return m_preserveOrder;
  }

  /**
   * @return Returns the includedGroups. Note: do not modify the returned value, use {@link
   *     #addIncludedGroup(String)}.
   */
  public List<String> getIncludedGroups() {
    if (m_parentSuite != null) {
      return m_parentSuite.getIncludedGroups();
    } else if (m_xmlGroups != null && (m_xmlGroups.getRun() != null)) {
      return m_xmlGroups.getRun().getIncludes();
    } else {
      // deprecated. Use mutable list because there are unit tests which modifies it
      return new ArrayList<>();
    }
  }

  /** Creates the {@code <groups>} and {@code <run>} pair on first use, and returns the run. */
  private XmlRun groupsRun() {
    XmlGroups groups = groups();
    XmlRun run = groups.getRun();
    if (run == null) {
      run = new XmlRun();
      groups.setRun(run);
    }
    return run;
  }

  /** Creates the {@code <groups>} element on first use, and returns it. */
  private XmlGroups groups() {
    XmlGroups groups = m_xmlGroups;
    if (groups == null) {
      groups = new XmlGroups();
      m_xmlGroups = groups;
    }
    return groups;
  }

  public void addIncludedGroup(String g) {
    groupsRun().onInclude(g);
  }

  /** @param g - The list of groups to include. */
  public void setIncludedGroups(List<String> g) {
    List<String> includes = groupsRun().getIncludes();
    includes.clear();
    includes.addAll(g);
  }

  /** @param g The excludedGrousps to set. */
  public void setExcludedGroups(List<String> g) {
    List<String> excludes = groupsRun().getExcludes();
    excludes.clear();
    excludes.addAll(g);
  }

  /**
   * @return Returns the excludedGroups. Note: do not modify the returned value, use {@link
   *     #addExcludedGroup(String)}.
   */
  public List<String> getExcludedGroups() {
    if (m_parentSuite != null) {
      return m_parentSuite.getExcludedGroups();
    } else if (m_xmlGroups != null && (m_xmlGroups.getRun() != null)) {
      return m_xmlGroups.getRun().getExcludes();
    } else {
      return Collections.emptyList();
    }
  }

  public void addExcludedGroup(String g) {
    groupsRun().onExclude(g);
  }

  public Boolean getGroupByInstances() {
    return m_groupByInstances;
  }

  public void setGroupByInstances(boolean f) {
    m_groupByInstances = f;
  }

  /**
   * @return - Whether {@code @Factory} produced test class instances should be created lazily
   *     (just-in-time) for this suite. A {@code null} value means the attribute was not specified
   *     at the suite level, in which case the {@link org.testng.TestNG} configuration decides
   *     (default eager).
   */
  public @Nullable Boolean getLazyFactory() {
    return m_lazyFactory;
  }

  public void setLazyFactory(@Nullable Boolean lazyFactory) {
    m_lazyFactory = lazyFactory;
  }

  public void addListener(String listener) {
    m_listeners.add(listener);
  }

  public Boolean getAllowReturnValues() {
    return m_allowReturnValues;
  }

  public void setAllowReturnValues(Boolean allowReturnValues) {
    m_allowReturnValues = allowReturnValues;
  }

  private @Nullable XmlGroups m_xmlGroups;

  public void setGroups(@Nullable XmlGroups xmlGroups) {
    m_xmlGroups = xmlGroups;
  }

  public void onParameterElement(String name, String value) {
    getParameters().put(name, value);
  }

  public void onListenerElement(String className) {
    addListener(className);
  }

  public void onSuiteFilesElement(String path) {
    getSuiteFiles().add(path);
  }

  public void onPackagesElement(String name) {
    getPackages().add(new XmlPackage(name));
  }

  /**
   * Does nothing. TestNG does not call this method, and keeps it only so that code compiled against
   * it still links.
   */
  public void onMethodSelectorElement(String language, String name, String priority) {}

  /** @return the {@code <groups>} element, or {@code null} if the suite declares none. */
  public @Nullable XmlGroups getGroups() {
    return m_xmlGroups;
  }

  public void addTest(XmlTest test) {
    getTests().add(test);
  }

  public Collection<String> getPackageNames() {
    List<String> result = new ArrayList<>();
    for (XmlPackage p : getPackages()) {
      result.add(p.getName());
    }
    return result;
  }
}
