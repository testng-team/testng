package org.testng.otr;

import static org.opentest4j.reporting.events.core.CoreFactory.cpuCores;
import static org.opentest4j.reporting.events.core.CoreFactory.infrastructure;
import static org.opentest4j.reporting.events.core.CoreFactory.operatingSystem;
import static org.opentest4j.reporting.events.java.JavaFactory.javaVersion;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.opentest4j.reporting.events.api.DocumentWriter;
import org.opentest4j.reporting.events.api.NamespaceRegistry;
import org.opentest4j.reporting.events.core.Infrastructure;
import org.opentest4j.reporting.events.root.Event;
import org.opentest4j.reporting.events.root.Events;
import org.opentest4j.reporting.events.root.RootFactory;
import org.opentest4j.reporting.events.root.Started;
import org.opentest4j.reporting.schema.Namespace;
import org.testng.log4testng.Logger;

/**
 * Writes the events of one run. The first error ends the report, not the run: the writer logs it
 * once, and ignores the events that follow. The caller must hold a lock.
 */
final class ReportWriter {

  /** Opens the place that the report goes to. */
  @FunctionalInterface
  interface Destination {
    Writer open() throws IOException;
  }

  private static final Logger LOGGER = Logger.getLogger(ReportWriter.class);

  private final String description;
  private @Nullable DocumentWriter<Events> document;
  private int lastId;

  /** Opens the destination and writes the start of the report. */
  ReportWriter(String description, Destination destination) {
    this.description = description;
    guard(
        () -> {
          Writer writer = destination.open();
          try {
            document = Events.createDocumentWriter(namespaces(), writer);
          } catch (Exception e) {
            writer.close();
            throw e;
          }
          // No host name and no user name: they can be personal, and a report often leaves the
          // machine.
          document.append(
              infrastructure(),
              infrastructure ->
                  infrastructure
                      .append(operatingSystem(System.getProperty("os.name")))
                      .append(cpuCores(Runtime.getRuntime().availableProcessors()))
                      .append(javaVersion(System.getProperty("java.version")))
                      .append(
                          ExtensionElement.<Infrastructure>testng("run"),
                          run -> run.with("id", UUID.randomUUID())));
        });
  }

  private static NamespaceRegistry namespaces() {
    return NamespaceRegistry.builder(Namespace.REPORTING_CORE)
        .add("e", Namespace.REPORTING_EVENTS)
        .add("java", Namespace.REPORTING_JAVA)
        .add("testng", ExtensionElement.TESTNG, ExtensionElement.TESTNG_SCHEMA_LOCATION)
        .build();
  }

  /** False when the report ended, also after an error. */
  boolean isOpen() {
    return document != null;
  }

  String nextId() {
    return String.valueOf(++lastId);
  }

  void started(String id, Instant time, String name, Consumer<Started> content) {
    guard(
        () -> {
          if (document != null) {
            document.append(RootFactory.started(id, time, name), content);
          }
        });
  }

  void reported(String id, Instant time, Consumer<Event> content) {
    guard(
        () -> {
          if (document != null) {
            document.append(RootFactory.reported(id, time), content);
          }
        });
  }

  void finished(String id, Instant time, Consumer<Event> content) {
    guard(
        () -> {
          if (document != null) {
            document.append(RootFactory.finished(id, time), content);
          }
        });
  }

  void close() {
    guard(
        () -> {
          DocumentWriter<Events> closing = document;
          document = null;
          if (closing != null) {
            closing.close();
          }
        });
  }

  private void guard(Action action) {
    try {
      action.run();
    } catch (Exception e) {
      LOGGER.warn(
          "TestNG cannot write the Open Test Reporting file "
              + description
              + ". The file is missing, incomplete, or from an earlier run. The tests and their results do not change.",
          e);
      abandon();
    }
  }

  /** Releases the file after an error. The document can be broken, so its end is not important. */
  private void abandon() {
    DocumentWriter<Events> broken = document;
    document = null;
    if (broken != null) {
      try {
        broken.close();
      } catch (Exception e) {
        LOGGER.debug("Cannot close " + description + " after an error: " + e);
      }
    }
  }

  @FunctionalInterface
  private interface Action {
    void run() throws Exception;
  }
}
