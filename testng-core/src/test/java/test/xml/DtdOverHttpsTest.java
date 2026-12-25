package test.xml;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;
import org.testng.xml.TestNGContentHandlerTestSupport;

/**
 * Tests which servers TestNG contacts to read a DTD, with and without the {@value
 * RuntimeBehavior#TESTNG_USE_UNSECURED_URL} option. Runs in {@code testng-memory.xml}, because
 * keytool starts a JVM.
 */
public class DtdOverHttpsTest {

  private static final byte[] DTD = "<!ELEMENT suite EMPTY>".getBytes(UTF_8);
  private static final char[] PASSWORD = "changeit".toCharArray();

  private final SSLSocketFactory socketFactory = HttpsURLConnection.getDefaultSSLSocketFactory();
  private final AtomicInteger httpRequests = new AtomicInteger();
  private HttpServer http;
  private HttpsServer https;
  private @Nullable String option;

  @BeforeClass
  public void startServers() throws Exception {
    SSLContext context = createContext();
    HttpsURLConnection.setDefaultSSLSocketFactory(context.getSocketFactory());

    http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    https = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    https.setHttpsConfigurator(new HttpsConfigurator(context));
    byte[] jar = createJar();
    for (HttpServer server : new HttpServer[] {http, https}) {
      serve(server, "/suite.dtd", DTD);
      serve(server, "/suite.jar", jar);
    }
    redirect("/to-http.dtd", url(http, "/suite.dtd"));
    redirect("/to-https.dtd", url(https, "/suite.dtd"));
    redirect("/to-http.jar", url(http, "/suite.jar"));
    redirect("/to-file.dtd", "file:///suite.dtd");
    http.start();
    https.start();
  }

  @AfterClass(alwaysRun = true)
  public void stopServers() {
    HttpsURLConnection.setDefaultSSLSocketFactory(socketFactory);
    if (http != null) {
      http.stop(0);
    }
    if (https != null) {
      https.stop(0);
    }
  }

  @BeforeMethod
  public void clearOption() {
    option = System.clearProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);
    httpRequests.set(0);
  }

  @AfterMethod(alwaysRun = true)
  public void restoreOption() {
    if (option == null) {
      System.clearProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);
    } else {
      System.setProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL, option);
    }
  }

  @Test
  public void anHttpUrlIsRefusedBeforeTheRequest() {
    assertNeedsTheOption(url(http, "/suite.dtd"));
  }

  @Test
  public void aRedirectToHttpNeedsTheOption() throws IOException {
    String url = url(https, "/to-http.dtd");
    assertNeedsTheOption(url);

    System.setProperty(RuntimeBehavior.TESTNG_USE_UNSECURED_URL, "true");
    assertThat(read(url)).isEqualTo(DTD);
    assertThat(httpRequests).hasValue(1);
  }

  /** A suite file can name a local DTD, but a server cannot. */
  @Test
  public void aRedirectToALocalFileNeedsTheOption() {
    assertNeedsTheOption(url(https, "/to-file.dtd"));
  }

  @Test
  public void aRedirectToHttpsNeedsNoOption() throws IOException {
    assertThat(read(url(https, "/to-https.dtd"))).isEqualTo(DTD);
  }

  /** The JDK downloads the jar, and does not follow a redirect to another protocol. */
  @Test
  public void aRedirectOfAJarToHttpIsNotFollowed() throws IOException {
    assertThat(read("jar:" + url(https, "/suite.jar") + "!/suite.dtd")).isEqualTo(DTD);

    assertThatThrownBy(() -> read("jar:" + url(https, "/to-http.jar") + "!/suite.dtd"))
        .isInstanceOf(IOException.class);
    assertThat(httpRequests).hasValue(0);
  }

  @Test
  public void anArchiveUrlCanHaveAQuery() throws IOException {
    String entry = "/suite.jar?version=1!/suite.dtd";
    assertThat(read("jar:" + url(https, entry))).isEqualTo(DTD);

    assertNeedsTheOption("jar:" + url(http, entry));
  }

  private void assertNeedsTheOption(String url) {
    assertThatThrownBy(() -> read(url))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(RuntimeBehavior.TESTNG_USE_UNSECURED_URL);
    assertThat(httpRequests).hasValue(0);
  }

  private static byte[] read(String url) throws IOException {
    URL parsed = URI.create(url).toURL();
    return TestNGContentHandlerTestSupport.readUrl(parsed);
  }

  private static String url(HttpServer server, String path) {
    String scheme = server instanceof HttpsServer ? "https" : "http";
    return scheme + "://127.0.0.1:" + server.getAddress().getPort() + path;
  }

  private void serve(HttpServer server, String path, byte[] content) {
    server.createContext(
        path,
        exchange -> {
          if (!(server instanceof HttpsServer)) {
            httpRequests.incrementAndGet();
          }
          exchange.sendResponseHeaders(HttpURLConnection.HTTP_OK, content.length);
          exchange.getResponseBody().write(content);
          exchange.close();
        });
  }

  private void redirect(String path, String location) {
    https.createContext(
        path,
        exchange -> {
          exchange.getResponseHeaders().add("Location", location);
          exchange.sendResponseHeaders(HttpURLConnection.HTTP_MOVED_TEMP, -1);
          exchange.close();
        });
  }

  private static byte[] createJar() throws IOException {
    ByteArrayOutputStream jar = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(jar)) {
      zip.putNextEntry(new ZipEntry("suite.dtd"));
      zip.write(DTD);
    }
    return jar.toByteArray();
  }

  /** Uses one new certificate for the server and for the client. */
  private static SSLContext createContext() throws Exception {
    Path directory = Files.createTempDirectory("testng-https");
    Path file = directory.resolve("server.p12");
    try {
      Process keytool =
          new ProcessBuilder(
                  Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                  "-genkeypair",
                  "-alias",
                  "server",
                  "-keyalg",
                  "RSA",
                  "-dname",
                  "CN=127.0.0.1",
                  "-ext",
                  "SAN=IP:127.0.0.1",
                  "-storetype",
                  "PKCS12",
                  "-storepass",
                  new String(PASSWORD),
                  "-keystore",
                  file.toString())
              .redirectErrorStream(true)
              .start();
      String output = new String(keytool.getInputStream().readAllBytes(), UTF_8);
      assertThat(keytool.waitFor()).as(output).isZero();

      KeyStore store = KeyStore.getInstance("PKCS12");
      try (InputStream input = Files.newInputStream(file)) {
        store.load(input, PASSWORD);
      }
      KeyManagerFactory keys =
          KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
      keys.init(store, PASSWORD);
      KeyStore trusted = KeyStore.getInstance("PKCS12");
      trusted.load(null, null);
      trusted.setCertificateEntry("server", store.getCertificate("server"));
      TrustManagerFactory trust =
          TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
      trust.init(trusted);
      SSLContext context = SSLContext.getInstance("TLS");
      context.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
      return context;
    } finally {
      Files.deleteIfExists(file);
      Files.delete(directory);
    }
  }
}
