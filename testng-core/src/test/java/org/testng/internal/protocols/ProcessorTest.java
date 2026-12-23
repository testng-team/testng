package org.testng.internal.protocols;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static test.TestHelper.createRandomDirectory;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.SkipException;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.xml.XmlPackage;

public class ProcessorTest {

  @DataProvider(name = "directoryNames")
  public Object[][] directoryNames() {
    return new Object[][] {{"plain"}, {"a+b"}, {"a b"}, {"100% %20"}, {"a#1 b"}};
  }

  @Test(dataProvider = "directoryNames")
  public void aFileUrlFindsTheClasses(String directoryName) throws Exception {
    Path directory = directoryWithClasses(directoryName);

    assertThat(scan(directory.toUri().toURL(), true))
        .containsExactlyInAnyOrder("acme.First", "acme.sub.Second");
    assertThat(scan(directory.toUri().toURL(), false)).containsExactly("acme.First");
  }

  @Test(description = "A class loader can have a URL with a space, as File.toURL() makes it")
  public void aFileUrlWithoutEscapesFindsTheClasses() throws Exception {
    Path directory = directoryWithClasses("a b");

    assertThat(scan(urlWithoutEscapes(directory), false)).containsExactly("acme.First");
  }

  @Test(description = "A class loader keeps its own URL as it is, and escapes the package")
  public void aFileUrlWithASpaceAndAnEscapeFindsTheClasses() throws Exception {
    Path root = directoryWithClasses("a b");
    Files.createFile(Files.createDirectory(root.resolve("sub#1")).resolve("Third.class"));

    try (URLClassLoader loader = new URLClassLoader(new URL[] {urlWithoutEscapes(root)}, null)) {
      URL url = Objects.requireNonNull(loader.getResource("sub#1"));

      assertThat(url).asString().contains("a b/sub%231");
      assertThat(scan(url, false)).containsExactly("acme.Third");
    }
  }

  @Test(dataProvider = "directoryNames", description = "The host localhost is this computer")
  public void aFileUrlWithTheLocalHostFindsTheClasses(String directoryName) throws Exception {
    Path directory = directoryWithClasses(directoryName);
    URL url = new URL("file", "localhost", directory.toUri().getRawPath());

    assertThat(url).asString().startsWith("file://localhost/");
    assertThat(scan(url, false)).containsExactly("acme.First");
  }

  @DataProvider(name = "urlsOfNoPath")
  public Object[][] urlsOfNoPath() {
    return new Object[][] {{"?v=1"}, {"#a"}, {"a b/?v=1"}, {"a b/#a"}, {"a b/100%/"}};
  }

  @Test(
      dataProvider = "urlsOfNoPath",
      description = "A query, a fragment, and an escape that is not correct")
  public void aFileUrlThatIsNotAPathStopsTheScan(String end) throws Exception {
    URI directory = createRandomDirectory().toUri();

    for (URL url :
        List.of(
            new URL(directory + end), new URL("file://localhost" + directory.getRawPath() + end))) {
      assertThatThrownBy(() -> scan(url, true))
          .isInstanceOf(UnhandledIOException.class)
          .hasMessageContaining(url.toString());
    }
  }

  @Test(
      dataProvider = "directoryNames",
      description = "Equinox gives the URL of the file as File.toURL() makes it")
  public void anEclipseBundleFindsTheClasses(String directoryName) throws Exception {
    Path directory = directoryWithClasses(directoryName);

    assertThat(scan(bundleUrl(new EclipseConnection(urlWithoutEscapes(directory))), false))
        .containsExactly("acme.First");
  }

  @Test(description = "On macOS, javac can write the accent of a name as a character of its own")
  public void aDecomposedFileNameGivesTheComposedClassNameOnMacOs() throws Exception {
    boolean isMac = System.getProperty("os.name").startsWith("Mac");

    // A zip file can hold these names with any locale. The C locale of Linux rejects them.
    Path zip = createRandomDirectory().resolve("classes.zip");
    try (FileSystem files = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
      Path directory = files.getPath("/");
      Path sub = Files.createDirectory(directory.resolve("e\u0301te\u0301"));
      Files.createFile(sub.resolve("Cafe\u0301.class"));

      assertThat(Processor.findClassesInDirPackage("acme", List.of(), List.of(), directory, true))
          .containsExactly(
              isMac ? "acme.\u00e9t\u00e9.Caf\u00e9" : "acme.e\u0301te\u0301.Cafe\u0301");
    }
  }

  @Test
  public void aBundleWithoutAFileHasNoClasses() throws Exception {
    assertThat(scan(bundleUrl(new EclipseConnection(null)), true)).isEmpty();
    assertThat(scan(bundleUrl(new OtherConnection()), true)).isEmpty();
  }

  @Test
  public void aMissingDirectoryHasNoClasses() throws Exception {
    Path directory = createRandomDirectory();
    Path file = Files.createFile(directory.resolve("file"));

    assertThat(scan(directory.resolve("missing").toUri().toURL(), true)).isEmpty();
    assertThat(scan(file.toUri().toURL(), true)).isEmpty();
  }

  @Test(description = "The classes found before the failure would be only a part of the tests")
  public void aDirectoryThatCannotBeReadStopsTheScan() throws Exception {
    Path unreadable = unreadableDirectory();
    URL url = unreadable.toUri().toURL();

    for (URL each : List.of(url, bundleUrl(new EclipseConnection(url)))) {
      assertThatThrownBy(() -> scan(each, true))
          .isInstanceOf(UnhandledIOException.class)
          .hasMessageContaining(unreadable.toString())
          .hasCauseInstanceOf(FileSystemException.class);
    }
  }

  @Test(description = "The entry may be a directory with tests")
  public void anEntryThatCannotBeReadStopsTheScan() throws Exception {
    Path unreadable = unreadableDirectory();
    URL url = Objects.requireNonNull(unreadable.getParent()).toUri().toURL();

    assertThatThrownBy(() -> scan(url, true))
        .isInstanceOf(UnhandledIOException.class)
        .hasMessageContaining(unreadable.toString())
        .hasCauseInstanceOf(FileSystemException.class);
  }

  @Test
  public void aBrokenLinkIsNotADirectory() throws Exception {
    Path directory = directoryWithClasses("plain");
    try {
      Files.createSymbolicLink(directory.resolve("broken"), directory.resolve("missing"));
    } catch (IOException | UnsupportedOperationException e) {
      throw new SkipException("Windows needs a privilege to create a symbolic link", e);
    }

    assertThat(scan(directory.toUri().toURL(), true))
        .containsExactlyInAnyOrder("acme.First", "acme.sub.Second");
  }

  @Test(description = "An Eclipse bundle that cannot give its file is an error, not an empty one")
  public void aBundleThatCannotBeReadStopsTheScan() throws Exception {
    URL url = bundleUrl(null);

    assertThatThrownBy(() -> scan(url, true))
        .isInstanceOf(UnhandledIOException.class)
        .hasMessageContaining(url.toString());
  }

  @Test(description = "A suite does not run without the tests that the scan did not find")
  public void aPackageThatCannotBeReadIsAnError() throws Exception {
    URL url = unreadableDirectory().toUri().toURL();
    ClassLoader loader =
        new ClassLoader(null) {
          @Override
          protected Enumeration<URL> findResources(String name) {
            return Collections.enumeration(List.of(url));
          }
        };
    Thread thread = Thread.currentThread();
    ClassLoader previous = thread.getContextClassLoader();
    thread.setContextClassLoader(loader);
    try {
      assertThatThrownBy(() -> new XmlPackage("acme.unreadable").getXmlClasses())
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining("acme.unreadable")
          .hasRootCauseInstanceOf(FileSystemException.class);
    } finally {
      thread.setContextClassLoader(previous);
    }
  }

  private static List<String> scan(URL url, boolean recursive) {
    Input input =
        Input.Builder.newBuilder()
            .forPackageWithoutWildCards("acme")
            .withRecursive(recursive)
            .build();
    return Processor.newInstance(url.getProtocol()).process(input, url);
  }

  private static Path directoryWithClasses(String name) throws IOException {
    Path directory = createRandomDirectory().resolve(name);
    Files.createDirectories(directory.resolve("sub"));
    Files.createFile(directory.resolve("First.class"));
    Files.createFile(directory.resolve("notes.txt"));
    Files.createFile(directory.resolve("sub").resolve("Second.class"));
    return directory;
  }

  /**
   * Returns a directory that this account cannot read, also when it is an administrator.
   *
   * <p>On Windows, an access rule denies it. A rule does not stop an administrator on the other
   * systems, so there it is a symbolic link to itself. On Windows, such a link is not a directory.
   */
  private static Path unreadableDirectory() throws IOException {
    Path directory = createRandomDirectory().resolve("unreadable");
    if (!Files.getFileStore(directory.getParent())
        .supportsFileAttributeView(AclFileAttributeView.class)) {
      return Files.createSymbolicLink(directory, directory);
    }
    Files.createDirectory(directory);
    AclFileAttributeView view = Files.getFileAttributeView(directory, AclFileAttributeView.class);
    List<AclEntry> rules = new ArrayList<>(view.getAcl());
    // The first rule that applies wins.
    rules.add(
        0,
        AclEntry.newBuilder()
            .setType(AclEntryType.DENY)
            .setPrincipal(view.getOwner())
            .setPermissions(AclEntryPermission.LIST_DIRECTORY)
            .build());
    view.setAcl(rules);
    return directory;
  }

  @SuppressWarnings("deprecation") // The point is that this method does not escape.
  private static URL urlWithoutEscapes(Path path) throws MalformedURLException {
    return path.toFile().toURL();
  }

  private static URL bundleUrl(@Nullable URLConnection connection) throws MalformedURLException {
    return new URL(
        null,
        "bundleresource://1.fwk/acme/",
        new URLStreamHandler() {
          @Override
          protected URLConnection openConnection(URL url) throws IOException {
            if (connection == null) {
              throw new IOException("The bundle is closed");
            }
            return connection;
          }
        });
  }

  /** Has the method that TestNG looks for in the connections of Equinox. */
  public static class EclipseConnection extends OtherConnection {
    private final @Nullable URL file;

    EclipseConnection(@Nullable URL file) throws MalformedURLException {
      this.file = file;
    }

    public @Nullable URL getFileURL() {
      return file;
    }
  }

  private static class OtherConnection extends URLConnection {
    OtherConnection() throws MalformedURLException {
      super(new URL("file:/"));
    }

    @Override
    public void connect() {}
  }
}
