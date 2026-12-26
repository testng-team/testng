package org.testng.otr;

import org.jspecify.annotations.Nullable;
import org.opentest4j.reporting.events.api.ChildElement;
import org.opentest4j.reporting.events.api.Context;
import org.opentest4j.reporting.events.api.Element;
import org.opentest4j.reporting.events.api.Factory;
import org.opentest4j.reporting.schema.Namespace;
import org.opentest4j.reporting.schema.QualifiedName;

/** An element that the event API of Open Test Reporting has no factory for. */
final class ExtensionElement<P extends Element<P>> extends ChildElement<P, ExtensionElement<P>> {

  /** The experimental TestNG namespace. The schema is {@code testng-otr-0.1.0.xsd}. */
  static final Namespace TESTNG = Namespace.of("https://testng.org/otr/experimental/0.1.0");

  /**
   * Nothing serves this address. {@code catalog.xml} maps it to the copy of the schema in the jar.
   */
  static final String TESTNG_SCHEMA_LOCATION =
      "https://testng.org/otr/experimental/testng-otr-0.1.0.xsd";

  private final Namespace namespace;

  private ExtensionElement(Context context, QualifiedName name) {
    super(context, name);
    this.namespace = name.getNamespace();
  }

  /** Creates an element of the TestNG namespace. */
  static <P extends Element<P>> Factory<ExtensionElement<P>> testng(String name) {
    return context -> new ExtensionElement<>(context, QualifiedName.of(TESTNG, name));
  }

  /**
   * Creates the standard {@code java:throwable} element from a text that already exists. The
   * factory of Open Test Reporting prints the exception while it holds the lock of the document.
   * The code of the exception can then block the other test threads, or throw in the middle of an
   * event.
   */
  static <P extends Element<P>> Factory<ExtensionElement<P>> throwable(RenderedThrowable thrown) {
    return context -> {
      ExtensionElement<P> element =
          new ExtensionElement<>(context, org.opentest4j.reporting.events.java.Throwable.ELEMENT);
      element.with("type", thrown.type).with("assertionError", thrown.assertionError);
      element.withCDataSection(thrown.stackTrace);
      return element;
    };
  }

  /** Adds an attribute, unless the value is {@code null}. */
  ExtensionElement<P> with(String name, @Nullable Object value) {
    if (value != null) {
      withAttribute(QualifiedName.of(namespace, name), value.toString());
    }
    return this;
  }
}
