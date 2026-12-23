package org.testng;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.jspecify.annotations.Nullable;
import org.testng.internal.Utils;
import org.testng.util.Strings;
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

  List<XmlSuite> extractSuitesFrom(File jarFile) {
    try {

      Utils.log("TestNG", 2, "Trying to open jar file:" + jarFile);

      List<String> classes = new ArrayList<>();
      boolean foundTestngXml = testngXmlExistsInJar(jarFile, classes);
      if (!foundTestngXml) {
        Utils.log(
            "TestNG",
            1,
            "Couldn't find the " + xmlPathInJar + " in the jar file, running all the classes");
        XmlSuite suite = XmlSuiteUtils.newXmlSuiteUsing(classes);
        suite.setParallel(this.mode);
        suites.add(suite);
      }
    } catch (IOException ex) {
      throw new TestNGException(ex);
    }
    return suites;
  }

  private boolean testngXmlExistsInJar(File jarFile, List<String> classes) throws IOException {
    try (JarFile jf = new JarFile(jarFile)) {
      Enumeration<JarEntry> entries = jf.entries();
      File file = java.nio.file.Files.createTempDirectory("testngXmlPathInJar-").toFile();
      String suitePath = null;

      while (entries.hasMoreElements()) {
        JarEntry je = entries.nextElement();
        String jeName = je.getName();
        // Always take the suite that the user selected. When no parser accepts it, the parse below
        // reports the error. To skip it would run every class of the jar instead.
        if (matchesXmlPathInJar(je) || Parser.canParse(jeName.toLowerCase(Locale.ROOT))) {
          InputStream inputStream = jf.getInputStream(je);
          File copyFile = new File(file, jeName);
          if (!copyFile.toPath().normalize().startsWith(file.toPath().normalize())) {
            throw new IOException("Bad zip entry");
          }
          copyFile.getParentFile().mkdirs();
          Files.copy(inputStream, copyFile.toPath());
          if (matchesXmlPathInJar(je)) {
            suitePath = copyFile.toString();
          }
        } else if (isJavaClass(je)) {
          classes.add(constructClassName(je));
        }
      }

      if (Strings.isNullOrEmpty(suitePath)) {
        Utils.log("TestNG", 1, "Not found '%s' in '%s'.".formatted(xmlPathInJar, jarFile));
        return false;
      }

      Collection<XmlSuite> parsedSuites;
      try {
        parsedSuites = Parser.parse(suitePath, processor);
      } finally {
        delete(file);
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
  }

  private void delete(File f) throws IOException {
    if (f.isDirectory()) {
      for (File c : Objects.requireNonNull(f.listFiles())) {
        delete(c);
      }
    }
    Files.deleteIfExists(f.toPath());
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
