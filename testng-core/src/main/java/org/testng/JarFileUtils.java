package org.testng;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.internal.Utils;
import org.testng.xml.IPostProcessor;
import org.testng.xml.XmlSuite;
import org.testng.xml.internal.Parser;
import org.testng.xml.internal.TestNamesMatcher;
import org.testng.xml.internal.XmlSuiteUtils;

/**
 * Reads the suites to run from a jar file.
 *
 * <p>This class parses the suite file at {@code xmlPathInJar} in the jar. When test names are
 * given, it keeps only the {@code <test>} tags with those names. When the jar has no suite file,
 * this class builds one suite from the classes in the jar.
 */
class JarFileUtils {
  private final IPostProcessor processor;
  private final String xmlPathInJar;
  private final boolean ignoreMissedTestNames;
  private final @Nullable List<String> testNames;
  private final List<XmlSuite> suites = new ArrayList<>();
  private final XmlSuite.ParallelMode mode;

  JarFileUtils(IPostProcessor processor, String xmlPathInJar, @Nullable List<String> testNames) {
    this(processor, xmlPathInJar, testNames, XmlSuite.ParallelMode.NONE);
  }

  JarFileUtils(
      IPostProcessor processor,
      String xmlPathInJar,
      @Nullable List<String> testNames,
      XmlSuite.@Nullable ParallelMode mode) {
    this(processor, xmlPathInJar, testNames, mode, false);
  }

  JarFileUtils(
      IPostProcessor processor,
      String xmlPathInJar,
      @Nullable List<String> testNames,
      boolean ignoreMissedTestNames) {
    this(processor, xmlPathInJar, testNames, XmlSuite.ParallelMode.NONE, ignoreMissedTestNames);
  }

  JarFileUtils(
      IPostProcessor processor,
      String xmlPathInJar,
      @Nullable List<String> testNames,
      XmlSuite.@Nullable ParallelMode mode,
      boolean ignoreMissedTestNames) {
    this.processor = processor;
    this.xmlPathInJar = xmlPathInJar;
    this.testNames = testNames;
    this.mode = mode == null ? XmlSuite.ParallelMode.NONE : mode;
    this.ignoreMissedTestNames = ignoreMissedTestNames;
  }

  List<XmlSuite> extractSuitesFrom(String jarFile) {
    try {

      Utils.log("TestNG", 2, "Trying to open jar file:" + jarFile);

      List<String> classes = new ArrayList<>();
      boolean foundTestngXml = testngXmlExistsInJar(Path.of(jarFile), classes);
      if (!foundTestngXml) {
        Utils.log(
            "TestNG",
            1,
            "Couldn't find the " + xmlPathInJar + " in the jar file, running all the classes");
        XmlSuite suite = XmlSuiteUtils.newXmlSuiteUsing(classes);
        suite.setParallel(this.mode);
        suites.add(suite);
      }
    } catch (IOException | InvalidPathException ex) {
      throw new TestNGException(ex);
    }
    return suites;
  }

  private boolean testngXmlExistsInJar(Path jarFile, List<String> classes) throws IOException {
    Collection<XmlSuite> parsedSuites;
    // The suite can name other suite files of the jar, so the parser needs all of them on the disk.
    Path temporary = Files.createTempDirectory("testngXmlPathInJar-");
    // Not a finally block: when the parse and the deletion both fail, the exception of the parse
    // has to stay, with the other one as suppressed.
    Closeable copies = () -> delete(temporary);
    try (copies) {
      // The check of the names of the entries needs a path without "." or "..".
      Path directory = temporary.toRealPath();
      Path suiteFile = extractSuiteFiles(jarFile, directory, classes);
      if (suiteFile == null) {
        Utils.log("TestNG", 1, "Not found '%s' in '%s'.".formatted(xmlPathInJar, jarFile));
        return false;
      }
      parsedSuites = Parser.parse(suiteFile.toString(), processor);
    }

    boolean addedSuite = false;
    for (XmlSuite suite : parsedSuites) {
      if (testNames == null) {
        suites.add(suite);
        addedSuite = true;
      } else {
        TestNamesMatcher testNamesMatcher =
            new TestNamesMatcher(suite, testNames, ignoreMissedTestNames);
        boolean validationResult = testNamesMatcher.validateMissMatchedTestNames();
        if (validationResult) {
          suites.addAll(testNamesMatcher.getSuitesMatchingTestNames());
          addedSuite = true;
        } else {
          Utils.error("None of '%s' found in '%s'.".formatted(testNames, suite));
        }
      }
    }
    return addedSuite;
  }

  /**
   * Copies the suite files of the jar to a directory, and adds the names of its classes to a list.
   *
   * @return the copy of the suite file to run, or {@code null} when the jar does not have it.
   */
  private @Nullable Path extractSuiteFiles(Path jarFile, Path directory, List<String> classes)
      throws IOException {
    Path suiteFile = null;
    try (JarFile jar = new JarFile(jarFile.toFile())) {
      for (JarEntry entry : Collections.list(jar.entries())) {
        // Always take the suite that the user selected. When no parser accepts it, the parse
        // reports the error. To skip it would run every class of the jar instead.
        if (matchesXmlPathInJar(entry)
            || Parser.canParse(entry.getName().toLowerCase(Locale.ROOT))) {
          Path copy = directory.resolve(entry.getName()).normalize();
          if (!copy.startsWith(directory)) {
            throw new IOException("Bad zip entry");
          }
          // The copy is below the directory, so it has a parent.
          Files.createDirectories(Objects.requireNonNull(copy.getParent()));
          try (InputStream content = jar.getInputStream(entry)) {
            Files.copy(content, copy);
          }
          if (matchesXmlPathInJar(entry)) {
            suiteFile = copy;
          }
        } else if (isJavaClass(entry)) {
          classes.add(constructClassName(entry));
        }
      }
    }
    return suiteFile;
  }

  private static void delete(Path directory) throws IOException {
    try (Stream<Path> files = Files.walk(directory)) {
      // A file comes after its directory, so the reverse order deletes it first.
      for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(file);
      }
    }
  }

  private boolean matchesXmlPathInJar(JarEntry je) {
    return je.getName().equals(xmlPathInJar);
  }

  private static boolean isJavaClass(JarEntry je) {
    String name = je.getName();
    if (je.isDirectory() || !name.endsWith(".class")) {
      return false;
    }
    // Skip module-info.class. It describes a module, and TestNG cannot load it as a class.
    // Skip everything under META-INF/ too. A multi-release jar keeps classes for other Java
    // versions in META-INF/versions/. Their paths would turn into bad class names, such as
    // META-INF.versions.9.module-info.
    return !name.startsWith("META-INF/") && !name.endsWith("module-info.class");
  }

  private static String constructClassName(JarEntry je) {
    int n = je.getName().length() - ".class".length();
    return je.getName().replace("/", ".").substring(0, n);
  }
}
