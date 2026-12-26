package org.testng.otr;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import javax.xml.parsers.DocumentBuilderFactory;
import org.jspecify.annotations.Nullable;
import org.opentest4j.reporting.tooling.core.converter.DefaultConverter;
import org.opentest4j.reporting.tooling.core.validator.DefaultValidator;
import org.opentest4j.reporting.tooling.core.validator.ValidationResult;
import org.testng.TestNG;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * A report that the official tools accepted: valid as events, converted, and valid as a hierarchy.
 * The tests read the hierarchy, so what they find there is what the conversion keeps.
 */
final class Report {

  static final String CORE = "https://schemas.opentest4j.org/reporting/core/0.2.0";
  static final String EVENTS = "https://schemas.opentest4j.org/reporting/events/0.2.0";
  static final String JAVA = "https://schemas.opentest4j.org/reporting/java/0.2.0";
  static final String TESTNG = ExtensionElement.TESTNG.getUri();

  /** A node of the hierarchy. */
  static final class Node {
    final Element element;

    private Node(Element element) {
      this.element = element;
    }

    String name() {
      return element.getAttribute("name");
    }

    String kind() {
      return Objects.requireNonNull(metadata("node", "kind"));
    }

    String id() {
      return Objects.requireNonNull(metadata("node", "id"));
    }

    @Nullable
    String metadata(String element, String attribute) {
      return in("metadata", element).map(found -> read(found, attribute)).orElse(null);
    }

    /** An attribute of {@code testng:outcome}. */
    @Nullable
    String outcome(String attribute) {
      return in("attachments", "outcome").map(found -> read(found, attribute)).orElse(null);
    }

    /** The standard status, or {@code null} when the node has none. */
    @Nullable
    String status() {
      return children(element, CORE, "result").stream()
          .map(result -> result.getAttribute("status"))
          .findFirst()
          .orElse(null);
    }

    List<Element> attempts() {
      return children(element, CORE, "attachments").stream()
          .flatMap(attachments -> children(attachments, TESTNG, "attempt").stream())
          .toList();
    }

    /** All the elements below this node that have this name. */
    List<Element> all(String namespace, String name) {
      return descendants(element, namespace, name);
    }

    private java.util.Optional<Element> in(String parent, String name) {
      return children(element, CORE, parent).stream()
          .flatMap(found -> children(found, TESTNG, name).stream())
          .findFirst();
    }

    private static @Nullable String read(Element element, String attribute) {
      return element.hasAttributeNS(TESTNG, attribute)
          ? element.getAttributeNS(TESTNG, attribute)
          : element.hasAttribute(attribute) ? element.getAttribute(attribute) : null;
    }

    @Override
    public String toString() {
      return kind() + " " + name();
    }
  }

  final int exitCode;
  final Path eventsFile;
  final Path hierarchyFile;
  final Document events;
  final Document hierarchy;

  private Report(int exitCode, Path eventsFile, Path hierarchyFile) throws Exception {
    this.exitCode = exitCode;
    this.eventsFile = eventsFile;
    this.hierarchyFile = hierarchyFile;
    this.events = parse(eventsFile);
    this.hierarchy = parse(hierarchyFile);
  }

  static Report of(Class<?>... classes) throws Exception {
    TestNG testng = newTestNG();
    testng.setTestClasses(classes);
    return of(testng);
  }

  /** Runs TestNG with the listener, then checks and converts the file. */
  static Report of(TestNG testng) throws Exception {
    Path events = Files.createTempDirectory("testng-otr").resolve("events.xml");
    testng.addListener(new OpenTestReportListener(events));
    testng.run();
    return read(events, testng.getStatus());
  }

  static Report read(Path events, int exitCode) throws Exception {
    assertValid(events);
    Path hierarchy = Files.createTempDirectory("testng-otr").resolve("hierarchy.xml");
    new DefaultConverter().convert(events, hierarchy);
    assertValid(hierarchy);
    Report report = new Report(exitCode, events, hierarchy);
    report.assertConversionKeepsTheTree();
    return report;
  }

  static TestNG newTestNG() {
    TestNG testng = new TestNG(false);
    testng.setVerbose(0);
    return testng;
  }

  static void assertValid(Path file) {
    ValidationResult result = validate(file);
    assertThat(result).as("%s", file).isEmpty();
  }

  /**
   * Validates with the schemas in the jars only. The validator downloads a schema that neither its
   * jar nor the catalog has, and only warns when it cannot. So this method also fails when
   * something asks for a connection.
   */
  static ValidationResult validate(Path file) {
    List<URI> connections = new CopyOnWriteArrayList<>();
    ProxySelector original = ProxySelector.getDefault();
    ProxySelector.setDefault(
        new ProxySelector() {
          @Override
          public List<Proxy> select(URI uri) {
            connections.add(uri);
            return List.of(Proxy.NO_PROXY);
          }

          @Override
          public void connectFailed(URI uri, SocketAddress address, IOException failure) {}
        });
    try {
      URI catalog =
          Objects.requireNonNull(Report.class.getResource("/META-INF/testng-otr/catalog.xml"))
              .toURI();
      ValidationResult result = new DefaultValidator(catalog).validate(file);
      assertThat(connections).as("connections to validate %s", file).isEmpty();
      return result;
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    } finally {
      ProxySelector.setDefault(original);
    }
  }

  /** The place of each node in the XML must agree with the ids that the events gave. */
  private void assertConversionKeepsTheTree() {
    Map<String, String> started = new HashMap<>();
    for (Element event : descendants(events.getDocumentElement(), EVENTS, "started")) {
      String id = event.getAttribute("id");
      assertThat(started.put(id, event.getAttribute("parentId") + " " + event.getAttribute("name")))
          .as("one start for the node %s", id)
          .isNull();
    }
    List<String> finished =
        descendants(events.getDocumentElement(), EVENTS, "finished").stream()
            .map(event -> event.getAttribute("id"))
            .toList();
    assertThat(finished).containsExactlyInAnyOrderElementsOf(started.keySet());
    Map<String, String> converted = new HashMap<>();
    for (Node node : nodes()) {
      Element parent = (Element) node.element.getParentNode();
      String parentId = isNode(parent) ? new Node(parent).id() : "";
      converted.put(node.id(), parentId + " " + node.name());
    }
    assertThat(converted).isEqualTo(started);
  }

  List<Node> nodes() {
    return descendants(hierarchy.getDocumentElement(), "*", "*").stream()
        .filter(Report::isNode)
        .map(Node::new)
        .toList();
  }

  private static boolean isNode(Element element) {
    return element.getLocalName().equals("root") || element.getLocalName().equals("child");
  }

  List<Node> nodes(String kind) {
    return nodes().stream().filter(node -> node.kind().equals(kind)).toList();
  }

  List<Node> invocations() {
    return nodes("INVOCATION");
  }

  Node node(String name) {
    List<Node> found = nodes().stream().filter(node -> node.name().equals(name)).toList();
    assertThat(found).as("nodes with the name %s", name).hasSize(1);
    return found.get(0);
  }

  /**
   * What a tool sees that knows nothing about TestNG, such as the JUnit plugin of Jenkins or
   * Allure: a node without a child is a test, and has the standard status.
   */
  Map<String, Long> standardCounts() {
    return nodes().stream()
        .filter(node -> node.all("*", "child").isEmpty())
        .collect(
            Collectors.groupingBy(
                node -> Objects.requireNonNullElse(node.status(), "none"), Collectors.counting()));
  }

  private static Document parse(Path file) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    return factory.newDocumentBuilder().parse(file.toFile());
  }

  static List<Element> children(Element parent, String namespace, String name) {
    return descendants(parent, namespace, name).stream()
        .filter(element -> parent.isSameNode(element.getParentNode()))
        .toList();
  }

  private static List<Element> descendants(Element parent, String namespace, String name) {
    org.w3c.dom.NodeList found = parent.getElementsByTagNameNS(namespace, name);
    List<Element> elements = new ArrayList<>();
    for (int i = 0; i < found.getLength(); i++) {
      elements.add((Element) found.item(i));
    }
    return elements;
  }
}
