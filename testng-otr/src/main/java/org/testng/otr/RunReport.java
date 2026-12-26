package org.testng.otr;

import static org.opentest4j.reporting.events.core.CoreFactory.attachments;
import static org.opentest4j.reporting.events.core.CoreFactory.data;
import static org.opentest4j.reporting.events.core.CoreFactory.metadata;
import static org.opentest4j.reporting.events.core.CoreFactory.reason;
import static org.opentest4j.reporting.events.core.CoreFactory.result;
import static org.opentest4j.reporting.events.core.CoreFactory.sources;
import static org.opentest4j.reporting.events.core.CoreFactory.tag;
import static org.opentest4j.reporting.events.core.CoreFactory.tags;
import static org.opentest4j.reporting.events.java.JavaFactory.classSource;
import static org.opentest4j.reporting.events.java.JavaFactory.methodSource;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.opentest4j.reporting.events.core.Attachments;
import org.opentest4j.reporting.events.core.Data;
import org.opentest4j.reporting.events.core.Metadata;
import org.opentest4j.reporting.events.core.Result;
import org.opentest4j.reporting.events.core.Result.Status;
import org.opentest4j.reporting.events.root.Event;
import org.testng.IDataProviderMethod;
import org.testng.IFactoryInstance;
import org.testng.ISuite;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.CustomAttribute;
import org.testng.log4testng.Logger;
import org.testng.otr.Invocation.Attempt;

/**
 * Turns the calls of TestNG into a tree of suites, tests, classes and invocations. It keeps the
 * nodes that are open, not the results. The caller must hold a lock.
 */
final class RunReport {

  private static final Logger LOGGER = Logger.getLogger(RunReport.class);

  /** The number of configuration methods that ended in each way. */
  private static final class Configurations {
    private int passed;
    private int failed;
    private int skipped;

    private void count(int status) {
      if (status == ITestResult.SUCCESS) {
        passed++;
      } else if (status == ITestResult.SKIP) {
        skipped++;
      } else {
        failed++;
      }
    }
  }

  private static final class SuiteNode {
    private final String id;
    private final IdentityHashMap<ITestContext, TestNode> tests = new IdentityHashMap<>();
    private final Configurations configurations = new Configurations();
    private boolean closed;

    private SuiteNode(String id) {
      this.id = id;
    }
  }

  private static final class TestNode {
    private final String id;
    private final Map<String, String> classIds = new LinkedHashMap<>();
    private final Configurations configurations = new Configurations();

    /** The attempts that run, by {@code ITestResult.id()}. */
    private final Map<String, Invocation> running = new LinkedHashMap<>();

    /** The invocations whose last attempt TestNG retries. */
    private final Map<Invocation.Key, Invocation> awaitingRetry = new HashMap<>();

    private boolean closed;

    private TestNode(String id) {
      this.id = id;
    }

    /** The methods with a retry that this report could not link. */
    private final Set<ITestNGMethod> unlinked = Collections.newSetFromMap(new IdentityHashMap<>());

    /** Removes the retries that are due for this method, on any row. */
    private List<Invocation> removeRetries(Invocation.Key key) {
      List<Invocation> removed = new ArrayList<>();
      awaitingRetry
          .entrySet()
          .removeIf(entry -> key.isSameMethod(entry.getKey()) && removed.add(entry.getValue()));
      return removed;
    }
  }

  private final ReportWriter writer;
  private final IdentityHashMap<ISuite, SuiteNode> suites = new IdentityHashMap<>();

  /**
   * In memory-friendly mode, each result holds a new copy of its method. So nothing links the
   * attempts of an invocation, and two attempts look like two invocations.
   */
  private final boolean methodsHaveIdentity = !Boolean.getBoolean("testng.memory.friendly");

  RunReport(ReportWriter writer) {
    this.writer = writer;
  }

  void close() {
    List.copyOf(suites.keySet()).forEach(this::suiteFinished);
    writer.close();
  }

  /** False after an error of the writer. Then nothing can reach the file any more. */
  boolean isOpen() {
    return writer.isOpen();
  }

  /** Releases the file, and leaves the open nodes as they are. */
  void abandon() {
    writer.close();
  }

  // Suites and tests

  void suiteStarted(ISuite suite) {
    suiteOf(suite);
  }

  /** TestNG can find this listener after the suite started, so any event can open the suite. */
  private SuiteNode suiteOf(ISuite suite) {
    return suites.computeIfAbsent(
        suite,
        key -> {
          SuiteNode node = new SuiteNode(writer.nextId());
          startContainer(node.id, null, "SUITE", suite.getName(), Instant.now(), null);
          return node;
        });
  }

  void suiteFinished(ISuite suite) {
    SuiteNode node = suiteOf(suite);
    if (node.closed) {
      return;
    }
    node.tests.values().forEach(this::finishTest);
    finishContainer(node.id, node.configurations);
    node.closed = true;
  }

  void testStarted(ITestContext context) {
    testOf(context);
  }

  private TestNode testOf(ITestContext context) {
    SuiteNode suite = suiteOf(context.getSuite());
    return suite.tests.computeIfAbsent(
        context,
        key -> {
          TestNode node = new TestNode(writer.nextId());
          node.closed = suite.closed;
          if (!suite.closed) {
            startContainer(node.id, suite.id, "TEST", context.getName(), Instant.now(), null);
          }
          return node;
        });
  }

  void testFinished(ITestContext context) {
    finishTest(testOf(context));
  }

  private void finishTest(TestNode test) {
    if (test.closed) {
      return;
    }
    List<Invocation> waiting = new ArrayList<>(test.awaitingRetry.values());
    waiting.forEach(this::finishWithoutLastAttempt);
    test.running.values().forEach(this::finishWithoutEnd);
    test.awaitingRetry.clear();
    test.running.clear();
    test.classIds.values().forEach(id -> finishContainer(id, null));
    test.classIds.clear();
    finishContainer(test.id, test.configurations);
    test.closed = true;
  }

  /** Returns the open node that the events of a result go to, or {@code null} when it is late. */
  private @Nullable TestNode openTestOf(ITestResult result) {
    ITestContext context = result.getTestContext();
    TestNode test = context == null ? null : testOf(context);
    if (test == null || test.closed) {
      LOGGER.debug("No open <test> for the result of " + result.getMethod().getQualifiedName());
      return null;
    }
    return test;
  }

  private String classOf(TestNode test, ITestResult result, Instant start) {
    String className = result.getTestClass().getName();
    return test.classIds.computeIfAbsent(
        className,
        key -> {
          String id = writer.nextId();
          startContainer(id, test.id, "CLASS", className, start, className);
          return id;
        });
  }

  private void startContainer(
      String id,
      @Nullable String parentId,
      String kind,
      String name,
      Instant start,
      @Nullable String className) {
    writer.started(
        id,
        start,
        name,
        started -> {
          if (parentId != null) {
            started.withParentId(parentId);
          }
          started.append(metadata(), node(kind, id, parentId));
          if (className != null) {
            started.append(sources(), sources -> sources.append(classSource(className)));
          }
        });
  }

  private void finishContainer(String id, @Nullable Configurations configurations) {
    writer.finished(
        id,
        Instant.now(),
        finished -> {
          // No status: TestNG has none for a suite, a <test> or a class.
          if (configurations != null) {
            finished.append(
                attachments(),
                attachments ->
                    attachments.append(
                        ExtensionElement.<Attachments>testng("configurations"),
                        element ->
                            element
                                .with("passed", configurations.passed)
                                .with("failed", configurations.failed)
                                .with("skipped", configurations.skipped)));
          }
        });
  }

  private static Consumer<Metadata> node(String kind, String id, @Nullable String parentId) {
    return metadata ->
        metadata.append(
            ExtensionElement.<Metadata>testng("node"),
            node -> node.with("kind", kind).with("id", id).with("parentId", parentId));
  }

  // Invocations

  void attemptStarted(ITestResult result, String name) {
    TestNode test = openTestOf(result);
    if (test != null) {
      test.running.put(result.id(), startAttempt(test, result, name));
    }
  }

  private Invocation startAttempt(TestNode test, ITestResult result, String name) {
    Invocation.Key key = Invocation.Key.of(result);
    Invocation retried = test.awaitingRetry.remove(key);
    if (retried != null) {
      retried.attempts++;
      return retried;
    }
    if (key.isRowUnknown()) {
      // This can be the retry of any row that waits for one. So the next result of such a row can
      // be its retry, or a new invocation. From here, this method has no history that is certain.
      List<Invocation> candidates = test.removeRetries(key);
      if (!candidates.isEmpty()) {
        test.unlinked.add(result.getMethod());
        candidates.forEach(this::finishWithoutLastAttempt);
      }
    }
    boolean historyKnown = methodsHaveIdentity && !test.unlinked.contains(result.getMethod());
    Instant start = startOf(result);
    String parentId = classOf(test, result, start);
    Invocation invocation = new Invocation(writer.nextId(), key, historyKnown);
    startInvocation(invocation, parentId, result, name, start);
    return invocation;
  }

  private void startInvocation(
      Invocation invocation, String parentId, ITestResult result, String name, Instant start) {
    ITestNGMethod method = result.getMethod();
    writer.started(
        invocation.id,
        start,
        name,
        started ->
            started
                .withParentId(parentId)
                .append(
                    metadata(),
                    metadata -> {
                      // TestNG gives the groups in no order.
                      List<String> groups = Arrays.stream(method.getGroups()).sorted().toList();
                      if (!groups.isEmpty()) {
                        metadata.append(
                            tags(),
                            tags -> {
                              for (String group : groups) {
                                tags.append(tag(group));
                              }
                            });
                      }
                      node("INVOCATION", invocation.id, parentId).accept(metadata);
                      describe(metadata, invocation.key, result);
                    })
                .append(sources(), sources -> appendMethod(sources, method)));
  }

  private static void appendMethod(
      org.opentest4j.reporting.events.core.Sources sources, ITestNGMethod method) {
    sources.append(
        methodSource(method.getRealClass().getName(), method.getMethodName()),
        source -> source.withMethodParameterTypes(Invocation.parameterTypes(method)));
  }

  private static void describe(Metadata metadata, Invocation.Key key, ITestResult result) {
    ITestNGMethod method = result.getMethod();
    IDataProviderMethod dataProvider = method.getDataProviderMethod();
    metadata.append(
        ExtensionElement.<Metadata>testng("invocation"),
        element -> {
          element
              .with("description", descriptionOf(method))
              .with("dataProvider", dataProvider == null ? null : dataProvider.getName())
              .with("rowIndex", key.rowIndex())
              .with(
                  "factoryIndex",
                  result.getFactoryInstance().map(IFactoryInstance::getIndex).orElse(null));
          for (CustomAttribute attribute : method.getAttributes()) {
            element.append(
                ExtensionElement.<ExtensionElement<Metadata>>testng("attribute"),
                child -> {
                  child.with("name", attribute.name());
                  for (String value : attribute.values()) {
                    child.append(
                        ExtensionElement.<ExtensionElement<ExtensionElement<Metadata>>>testng(
                            "value"),
                        text -> text.withContent(value));
                  }
                });
          }
        });
    int percentage = method.getSuccessPercentage();
    // An invocation on a pool has a copy of the method. The count of the copy is 1, and its
    // threadPoolSize does not tell that it is a copy. So the report cannot say that a count is
    // missing (GITHUB-3981).
    int count = method.getInvocationCount();
    if (percentage != 100 || count != 1) {
      metadata.append(
          ExtensionElement.<Metadata>testng("policy"),
          policy ->
              policy
                  .with("successPercentage", percentage == 100 ? null : percentage)
                  .with("invocationCount", count == 1 ? null : count));
    }
  }

  void attemptFinished(Attempt attempt, String name) {
    ITestResult result = attempt.result();
    TestNode test = openTestOf(result);
    if (test == null) {
      return;
    }
    Invocation invocation = test.running.remove(result.id());
    if (invocation == null) {
      invocation = replaced(test, Invocation.Key.of(result));
    }
    if (invocation == null) {
      // TestNG reports some results without onTestStart, for example when a data provider fails.
      invocation = startAttempt(test, result, name);
    }
    if (!result.wasRetried()) {
      finish(invocation, attempt);
      return;
    }
    Invocation retried = invocation;
    writer.reported(
        retried.id,
        endOf(result),
        event ->
            event.append(
                attachments(), attachments -> appendAttempt(attachments, retried, attempt)));
    if (retried.historyKnown && !retried.key.isRowUnknown()) {
      test.awaitingRetry.put(retried.key, retried);
    } else {
      finishWithoutLastAttempt(retried);
    }
  }

  /**
   * Finds the attempt that a result without a start ends. When a time-out stops an attempt, TestNG
   * can report a new result in place of the one that it started.
   */
  private static @Nullable Invocation replaced(TestNode test, Invocation.Key key) {
    if (key.isRowUnknown()) {
      return null;
    }
    for (Map.Entry<String, Invocation> entry : test.running.entrySet()) {
      if (entry.getValue().key.equals(key)) {
        test.running.remove(entry.getKey());
        return entry.getValue();
      }
    }
    return null;
  }

  private void finish(Invocation invocation, Attempt attempt) {
    ITestResult result = attempt.result();
    int status = result.getStatus();
    boolean passed = status == ITestResult.SUCCESS;
    RenderedThrowable thrown = attempt.thrown();
    writer.finished(
        invocation.id,
        endOf(result),
        finished -> {
          finished.append(
              attachments(),
              attachments -> {
                if (!attempt.parameters().isEmpty()) {
                  appendParameters(attachments, attempt);
                }
                appendAttempt(attachments, invocation, attempt);
                attachments.append(
                    ExtensionElement.<Attachments>testng("outcome"),
                    outcome -> {
                      outcome.with("status", nameOf(status));
                      appendHistory(outcome, invocation, passed);
                      outcome
                          .with(
                              "timedOut", ITestResult.wasFailureDueToTimeout(result) ? true : null)
                          .with(
                              "passedWithThrowable", passed && thrown != null ? thrown.type : null);
                      attempt.skipCauses().stream()
                          .distinct()
                          .forEach(
                              cause ->
                                  outcome.append(
                                      ExtensionElement.<ExtensionElement<Attachments>>testng(
                                          "skipCause"),
                                      element ->
                                          element
                                              .with("method", cause.getQualifiedName())
                                              .with("configuration", !cause.isTest())));
                    });
              });
          finished.append(
              result(standardStatus(status)),
              element -> {
                if (thrown != null && !passed) {
                  element.append(ExtensionElement.<Result>throwable(thrown));
                }
              });
        });
  }

  /** TestNG announced a retry, and nothing that this listener can link to it came after. */
  private void finishWithoutLastAttempt(Invocation invocation) {
    writer.finished(
        invocation.id,
        Instant.now(),
        // No standard result. The attempt failed, but nobody knows how the invocation ended.
        finished -> appendUnknownOutcome(finished));
  }

  /** TestNG started an attempt, and never reported its end. */
  private void finishWithoutEnd(Invocation invocation) {
    writer.finished(
        invocation.id,
        Instant.now(),
        finished -> {
          appendUnknownOutcome(finished);
          finished.append(
              result(Status.ABORTED),
              element -> element.append(reason("TestNG did not report the end of this attempt.")));
        });
  }

  private static void appendUnknownOutcome(Event finished) {
    finished.append(
        attachments(),
        attachments ->
            attachments.append(
                ExtensionElement.<Attachments>testng("outcome"),
                outcome -> outcome.with("history", "UNAVAILABLE")));
  }

  private static void appendHistory(
      ExtensionElement<Attachments> outcome, Invocation invocation, boolean passed) {
    if (invocation.historyKnown) {
      outcome
          .with("history", "COMPLETE")
          .with("attempts", invocation.attempts)
          .with("recovered", passed && invocation.attempts > 1);
    } else {
      outcome.with("history", "UNAVAILABLE");
    }
  }

  private static void appendAttempt(
      Attachments attachments, Invocation invocation, Attempt attempt) {
    ITestResult result = attempt.result();
    RenderedThrowable thrown = attempt.thrown();
    boolean retried = result.wasRetried();
    attachments.append(
        ExtensionElement.<Attachments>testng("attempt"),
        element -> {
          element
              .with("number", invocation.historyKnown ? invocation.attempts : null)
              .with("resultId", result.id())
              // TestNG retries a failed attempt only, then changes its status to SKIP.
              .with("status", retried ? "FAILURE" : nameOf(result.getStatus()))
              .with("retried", retried)
              .with("start", startOf(result))
              .with("end", endOf(result));
          if (retried && thrown != null) {
            element.append(ExtensionElement.<ExtensionElement<Attachments>>throwable(thrown));
          }
        });
  }

  private static void appendParameters(Attachments attachments, Attempt attempt) {
    Instant time = endOf(attempt.result());
    attachments.append(
        data(LocalDateTime.ofInstant(time, ZoneOffset.UTC)),
        data -> {
          // The factory writes LocalDateTime.toString(). That text has no time zone, and leaves out
          // the seconds when they are zero, which the schema refuses.
          data.withAttribute(Data.TIME, time.toString());
          List<String> parameters = attempt.parameters();
          for (int i = 0; i < parameters.size(); i++) {
            data.addEntry("parameter " + i, parameters.get(i));
          }
        });
  }

  // Configuration methods

  void configurationFinished(
      ITestResult result, @Nullable RenderedThrowable thrown, @Nullable ITestNGMethod forMethod) {
    ITestContext context = result.getTestContext();
    if (context == null) {
      return;
    }
    ITestNGMethod method = result.getMethod();
    String type = configurationType(method);
    SuiteNode suite = suiteOf(context.getSuite());
    // The after-suite methods run when each <test> is closed.
    boolean ofSuite = type.endsWith("_SUITE");
    TestNode test = ofSuite ? null : testOf(context);
    if (suite.closed || (test != null && test.closed)) {
      return;
    }
    (test == null ? suite.configurations : test.configurations).count(result.getStatus());
    if (result.getStatus() != ITestResult.FAILURE) {
      return;
    }
    Instant start = startOf(result);
    String parentId;
    if (test == null) {
      parentId = suite.id;
    } else {
      parentId = type.endsWith("_TEST") ? test.id : classOf(test, result, start);
    }
    String id = writer.nextId();
    writer.started(
        id,
        start,
        method.getMethodName(),
        started ->
            started
                .withParentId(parentId)
                .append(
                    metadata(),
                    metadata -> {
                      node("CONFIGURATION", id, parentId).accept(metadata);
                      metadata.append(
                          ExtensionElement.<Metadata>testng("configuration"),
                          element ->
                              element
                                  .with("type", type)
                                  .with(
                                      "forMethod",
                                      forMethod == null ? null : forMethod.getQualifiedName()));
                    })
                .append(sources(), sources -> appendMethod(sources, method)));
    writer.finished(
        id,
        endOf(result),
        finished ->
            finished.append(
                result(Status.ERRORED),
                element -> {
                  if (thrown != null) {
                    element.append(ExtensionElement.<Result>throwable(thrown));
                  }
                }));
  }

  private static String configurationType(ITestNGMethod method) {
    if (method.isBeforeSuiteConfiguration()) {
      return "BEFORE_SUITE";
    } else if (method.isAfterSuiteConfiguration()) {
      return "AFTER_SUITE";
    } else if (method.isBeforeTestConfiguration()) {
      return "BEFORE_TEST";
    } else if (method.isAfterTestConfiguration()) {
      return "AFTER_TEST";
    } else if (method.isBeforeClassConfiguration()) {
      return "BEFORE_CLASS";
    } else if (method.isAfterClassConfiguration()) {
      return "AFTER_CLASS";
    } else if (method.isBeforeGroupsConfiguration()) {
      return "BEFORE_GROUPS";
    } else if (method.isAfterGroupsConfiguration()) {
      return "AFTER_GROUPS";
    } else if (method.isBeforeMethodConfiguration()) {
      return "BEFORE_METHOD";
    }
    return "AFTER_METHOD";
  }

  // Values

  /** TestNG gives an empty text when the test has no description. */
  private static @Nullable String descriptionOf(ITestNGMethod method) {
    String description = method.getDescription();
    return description == null || description.isEmpty() ? null : description;
  }

  private static Status standardStatus(int status) {
    switch (status) {
      case ITestResult.SUCCESS:
        return Status.SUCCESSFUL;
      case ITestResult.SKIP:
        return Status.SKIPPED;
      default:
        // SUCCESS_PERCENTAGE_FAILURE too: the test failed, and it is a policy that accepts it.
        return Status.FAILED;
    }
  }

  private static @Nullable String nameOf(int status) {
    switch (status) {
      case ITestResult.SUCCESS:
        return "SUCCESS";
      case ITestResult.FAILURE:
        return "FAILURE";
      case ITestResult.SKIP:
        return "SKIP";
      case ITestResult.SUCCESS_PERCENTAGE_FAILURE:
        return "SUCCESS_PERCENTAGE_FAILURE";
      default:
        return null;
    }
  }

  private static Instant startOf(ITestResult result) {
    long millis = result.getStartMillis();
    return millis > 0 ? Instant.ofEpochMilli(millis) : Instant.now();
  }

  private static Instant endOf(ITestResult result) {
    Instant start = startOf(result);
    Instant end = Instant.ofEpochMilli(result.getEndMillis());
    return end.isBefore(start) ? start : end;
  }
}
