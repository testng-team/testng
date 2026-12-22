package org.testng.internal.protocols;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.testng.internal.Utils;

public abstract class Processor {

  protected static final String CLS_NAME = Processor.class.getSimpleName();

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
   * Returns the file part of a URL without its escapes.
   *
   * <p>{@link URLDecoder} is for HTML forms: it reads a plus sign as a space. In a URL path, a plus
   * sign is a plus sign.
   */
  public static String decodeFile(URL url) {
    return URLDecoder.decode(url.getFile().replace("+", "%2B"), UTF_8);
  }

  /** @param packagePath the path of the directory, as {@link #decodeFile(URL)} returns it. */
  protected static List<String> findClassesInDirPackage(
      String packageName,
      List<String> included,
      List<String> excluded,
      String packagePath,
      final boolean recursive) {
    // On Windows, the file part of a URL is "/C:/classes". Path rejects it with the first slash.
    boolean hasDrive = File.separatorChar == '\\' && packagePath.matches("/[A-Za-z]:.*");
    Path dir;
    try {
      dir = Path.of(hasDrive ? packagePath.substring(1) : packagePath);
    } catch (InvalidPathException e) {
      // No directory can have this name.
      return new ArrayList<>();
    }
    return findClassesInDirPackage(packageName, included, excluded, dir, recursive);
  }

  private static List<String> findClassesInDirPackage(
      String packageName,
      List<String> included,
      List<String> excluded,
      Path dir,
      boolean recursive) {
    if (!Files.isDirectory(dir)) {
      return new ArrayList<>();
    }
    Utils.log(CLS_NAME, 4, "Looking for test classes in the directory: " + dir);
    // Read the whole directory first, so that the recursion does not keep it open.
    List<Path> files = new ArrayList<>();
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
      entries.forEach(files::add);
    } catch (IOException | DirectoryIteratorException e) {
      Utils.log(CLS_NAME, 4, "Could not read the directory " + dir + ": " + e);
      return new ArrayList<>();
    }
    List<String> classes = new ArrayList<>();
    for (Path file : files) {
      String fileName = file.getFileName().toString();
      boolean isDirectory = Files.isDirectory(file);
      if (isDirectory && recursive) {
        classes.addAll(
            findClassesInDirPackage(
                makeFullClassName(packageName, fileName), included, excluded, file, true));
      } else if (!isDirectory && (fileName.endsWith(".class") || fileName.endsWith(".groovy"))) {
        String className = fileName.substring(0, fileName.lastIndexOf('.'));
        Utils.log(
            CLS_NAME, 4, "Found class " + className + ", seeing it if it's included or excluded");
        classes.addAll(includeOrExcludeClass(packageName, className, included, excluded));
      }
    }
    return classes;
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
