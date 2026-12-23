package org.testng.internal.protocols;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.testng.internal.Utils;

public abstract class Processor {

  protected static final String CLS_NAME = Processor.class.getSimpleName();
  private static final boolean IS_MAC = System.getProperty("os.name", "").startsWith("Mac");

  public static Processor newInstance(String protocol) {
    Processor instance;
    switch (protocol.toLowerCase(Locale.ROOT)) {
      case "file":
        instance = new FileProcessor();
        break;
      case "jar":
        instance = new JarProcessor();
        break;
      case "bundleresource":
        instance = new BundledResourceProcessor();
        break;
      default:
        instance = new NoOpProcessor();
    }
    return instance;
  }

  public abstract List<String> process(Input input, URL url);

  /**
   * Returns the classes in a directory. A directory that does not exist has no classes.
   *
   * @throws UnhandledIOException when a directory or an entry cannot be read. The classes that were
   *     found until then would be only a part of the tests.
   */
  protected static List<String> findClassesInDirPackage(
      String packageName,
      List<String> included,
      List<String> excluded,
      Path dir,
      boolean recursive) {
    Utils.log(CLS_NAME, 4, "Looking for test classes in the directory: " + dir);
    List<String> classes = new ArrayList<>();
    for (Path file : list(dir)) {
      String fileName = nameOf(file);
      if (isDirectory(file)) {
        if (recursive) {
          classes.addAll(
              findClassesInDirPackage(
                  makeFullClassName(packageName, fileName), included, excluded, file, true));
        }
      } else if (fileName.endsWith(".class") || fileName.endsWith(".groovy")) {
        String className = fileName.substring(0, fileName.lastIndexOf('.'));
        Utils.log(
            CLS_NAME, 4, "Found class " + className + ", seeing it if it's included or excluded");
        classes.addAll(includeOrExcludeClass(packageName, className, included, excluded));
      }
    }
    return classes;
  }

  /**
   * Returns the name of a file, as a Java name has it. On macOS, {@code javac} can write a file
   * whose name has an accent as a character of its own (NFD). The class in the file has the
   * composed form (NFC), and the JVM compares the two.
   */
  private static String nameOf(Path file) {
    String name = file.getFileName().toString();
    return IS_MAC ? Normalizer.normalize(name, Normalizer.Form.NFC) : name;
  }

  /** Reads the whole directory, so that it is closed before the scan goes into a subdirectory. */
  private static List<Path> list(Path dir) {
    try (Stream<Path> files = Files.list(dir)) {
      return files.toList();
    } catch (NoSuchFileException | NotDirectoryException e) {
      return List.of();
    } catch (IOException | UncheckedIOException e) {
      throw new UnhandledIOException("Could not read the directory " + dir, e);
    }
  }

  /** Not {@link Files#isDirectory}, which also returns false when the entry cannot be read. */
  private static boolean isDirectory(Path file) {
    try {
      return Files.readAttributes(file, BasicFileAttributes.class).isDirectory();
    } catch (NoSuchFileException e) {
      // A symbolic link to nothing, or a file that was deleted after the directory was read.
      return false;
    } catch (IOException e) {
      throw new UnhandledIOException("Could not read the attributes of " + file, e);
    }
  }

  private static String makeFullClassName(String pkg, String cls) {
    return pkg.length() > 0 ? pkg + "." + cls : cls;
  }

  protected static List<String> includeOrExcludeClass(
      String packageName, String className, List<String> included, List<String> excluded) {
    List<String> classes = new ArrayList<>();
    if (isIncluded(packageName, included, excluded)) {
      Utils.log(CLS_NAME, 4, "... Including class " + className);
      classes.add(makeFullClassName(packageName, className));
    } else {
      Utils.log(CLS_NAME, 4, "... Excluding class " + className);
    }
    return classes;
  }

  /** @return true if name should be included. */
  private static boolean isIncluded(String name, List<String> included, List<String> excluded) {
    //
    // If no includes nor excludes were specified, return true.
    //
    if (included.isEmpty() && excluded.isEmpty()) {
      return true;
    }
    boolean isIncluded = find(name, included);
    boolean isExcluded = find(name, excluded);
    boolean result;
    if (isIncluded && !isExcluded) {
      result = true;
    } else if (isExcluded) {
      result = false;
    } else {
      result = included.isEmpty();
    }
    return result;
  }

  private static boolean find(String name, List<String> list) {
    return list.stream().parallel().anyMatch(each -> Pattern.matches(each, name));
  }
}
