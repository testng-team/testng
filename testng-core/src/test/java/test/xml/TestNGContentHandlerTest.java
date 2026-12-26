package test.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;
import org.testng.xml.SuiteXmlParser;
import org.testng.xml.TestNGContentHandler;
import org.testng.xml.TestNGContentHandlerTestSupport;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.xml.sax.SAXException;
import test.SimpleBaseTest;

public class TestNGContentHandlerTest extends SimpleBaseTest {

  private @Nullable String unsecuredUrlOption;

  /** The servers of these tests use http. {@link DtdOverHttpsTest} tests the default. */
  @BeforeMethod
  public void allowUnsecuredUrls() {
    unsecuredUrlOption = System.setProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL, "true");
  }

  @AfterMethod(alwaysRun = true)
  public void restoreUnsecuredUrlOption() {
    if (unsecuredUrlOption == null) {
      System.clearProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);
    } else {
      System.setProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL, unsecuredUrlOption);
    }
  }

  @Test
  public void testDescriptionInclusion() throws Exception {
    final String xml = getPathToResource("xml/simple-suite-with-method-desc.xml");
    SuiteXmlParser parser = new SuiteXmlParser();
    TestNGContentHandler handler = new TestNGContentHandler(xml, false);
    parser.parse(new FileInputStream(xml), handler);
    List<XmlInclude> includes =
        handler.getSuite().getTests().get(0).getXmlClasses().get(0).getIncludedMethods();
    String desc = includes.get(0).getDescription();
    assertThat("simple-description").isEqualTo(desc);
  }

  @Test(description = "GITHUB-2501")
  public void ensureAppropriateConnectionObjectsAreUsed() throws IOException, SAXException {
    String xml = getPathToResource("xml/issue2501/2501.xml");
    SuiteXmlParser parser = new SuiteXmlParser();
    TestNGContentHandler handler = new TestNGContentHandler(xml, false);
    parser.parse(new FileInputStream(xml), handler);
    XmlClass xmlClass = handler.getSuite().getTests().get(0).getXmlClasses().get(0);
    assertThat(xmlClass.getSupportClass()).isEqualTo(test.xml.issue2501.TestClassSample.class);
  }

  @Test(description = "GITHUB-3316")
  public void resolverConfiguresDtdConnectionTimeouts() throws Exception {
    URLConnection connection =
        new URLConnection(new URL("https://testng.org/testng-1.1.dtd")) {
          @Override
          public void connect() throws IOException {}
        };

    TestNGContentHandlerTestSupport.configureConnection(connection);

    assertThat(connection.getConnectTimeout()).isEqualTo(10_000);
    assertThat(connection.getReadTimeout()).isEqualTo(10_000);
  }

  @Test(description = "GITHUB-3316")
  public void resolverBuffersAndClosesExternalDtd() throws Exception {
    byte[] content = "<!ELEMENT suite EMPTY>".getBytes(StandardCharsets.UTF_8);
    AtomicBoolean sourceClosed = new AtomicBoolean();
    URL dtd =
        new URL(
            null,
            "memory://testng.dtd",
            new URLStreamHandler() {
              @Override
              protected URLConnection openConnection(URL url) {
                return new URLConnection(url) {
                  @Override
                  public void connect() throws IOException {}

                  @Override
                  public ByteArrayInputStream getInputStream() {
                    return new ByteArrayInputStream(content) {
                      @Override
                      public void close() throws IOException {
                        sourceClosed.set(true);
                        super.close();
                      }
                    };
                  }
                };
              }
            });

    var resolved = TestNGContentHandlerTestSupport.readUrlAsInputSource(dtd);
    assertThat(sourceClosed).isTrue();
    try (var input = resolved.getByteStream()) {
      assertThat(input.readAllBytes()).isEqualTo(content);
    }
  }

  @Test(description = "GITHUB-3316")
  public void resolverFollowsOnlyOneRedirect() throws Exception {
    AtomicInteger secondRequests = new AtomicInteger();
    AtomicInteger thirdRequests = new AtomicInteger();
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/first",
        exchange -> {
          exchange.getResponseHeaders().add("Location", "/second");
          exchange.sendResponseHeaders(HttpURLConnection.HTTP_MOVED_TEMP, -1);
          exchange.close();
        });
    server.createContext(
        "/second",
        exchange -> {
          secondRequests.incrementAndGet();
          exchange.getResponseHeaders().add("Location", "/third");
          exchange.sendResponseHeaders(HttpURLConnection.HTTP_MOVED_TEMP, -1);
          exchange.close();
        });
    server.createContext(
        "/third",
        exchange -> {
          thirdRequests.incrementAndGet();
          exchange.sendResponseHeaders(HttpURLConnection.HTTP_OK, 0);
          exchange.close();
        });
    server.start();

    try {
      URL dtd = new URL("http://127.0.0.1:" + server.getAddress().getPort() + "/first");
      TestNGContentHandlerTestSupport.readUrl(dtd);
      assertThat(secondRequests).hasValue(1);
      assertThat(thirdRequests).hasValue(0);
    } finally {
      server.stop(0);
    }
  }

  @Test
  public void aRedirectToNoUrlIsAnError() throws Exception {
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          if (path.equals("/bad")) {
            exchange.getResponseHeaders().add("Location", "http://a|b/");
          } else if (path.equals("/unknown")) {
            exchange.getResponseHeaders().add("Location", "nosuchscheme:target");
          } else if (path.equals("/empty")) {
            exchange.getResponseHeaders().add("Location", "");
          }
          exchange.sendResponseHeaders(HttpURLConnection.HTTP_MOVED_TEMP, -1);
          exchange.close();
        });
    server.start();

    try {
      URI root = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
      for (String path : List.of("none", "bad", "unknown", "empty")) {
        assertThatThrownBy(
                () -> TestNGContentHandlerTestSupport.readUrl(root.resolve(path).toURL()))
            .as(path)
            .isInstanceOf(IOException.class)
            .hasMessageContaining("The redirect of " + root.resolve(path));
      }
    } finally {
      server.stop(0);
    }
  }

  public static class LocalTestClass {
    @Test
    public void helloWorld() {}
  }
}
