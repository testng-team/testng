package org.testng.internal.reporters;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;

/**
 * Turns the names of suites and tests into names of report directories. The reports still show the
 * names as they are.
 *
 * <p>The path of the output directory can go through symbolic links. But TestNG does not accept a
 * symbolic link, a junction or another special entry as the report directory of a suite or a test.
 * A change to the file system at the same time can still send a later write to another place.
 *
 * <p>Equal names get the same directory. On a file system that ignores case, names that differ only
 * in case can also get the same directory.
 */
public final class ReportPathResolver {
  private static final String ENCODED_PREFIX = "__testng_";
  private static final int MAX_PLAIN_BYTES = 180;
  private static final char[] HEX = "0123456789abcdef".toCharArray();

  private ReportPathResolver() {}

  /** Reports that TestNG could not read the attributes of a report directory. */
  public static final class InspectionException extends TestNGException {
    /**
     * Creates the exception.
     *
     * @param message the message.
     * @param cause the error from the file system.
     */
    public InspectionException(String message, IOException cause) {
      super(message, cause);
    }
  }

  /**
   * Returns a directory name for the name of a suite or a test. In one JVM, the same name always
   * gives the same result.
   *
   * <p>{@code isPlainComponent} decides which names stay as they are. For example, such a name uses
   * only letters, digits and a few punctuation characters, Windows does not reserve it, and {@link
   * #isFileName} accepts it. Each other name becomes {@code __testng_}, followed by a SHA-256 hash
   * of the name in hexadecimal. The hash reads the name as UTF-16 characters, not as UTF-8 bytes.
   * The file name encoding of the JVM can be different on another system, and then the result can
   * be too. A {@code null} name gives the same result as the name {@code "null"}.
   *
   * @param logicalName the name of the suite or the test, or {@code null}.
   * @return the directory name.
   */
  public static String component(@Nullable String logicalName) {
    String name = Objects.requireNonNullElse(logicalName, "null");
    if (isPlainComponent(name)) {
      return name;
    }
    try {
      MessageDigest hasher = MessageDigest.getInstance("SHA-256");
      for (int i = 0; i < name.length(); i++) {
        char character = name.charAt(i);
        hasher.update((byte) (character >>> 8));
        hasher.update((byte) character);
      }
      byte[] digest = hasher.digest();
      char[] encoded = new char[ENCODED_PREFIX.length() + digest.length * 2];
      ENCODED_PREFIX.getChars(0, ENCODED_PREFIX.length(), encoded, 0);
      for (int i = 0; i < digest.length; i++) {
        encoded[ENCODED_PREFIX.length() + i * 2] = HEX[(digest[i] >>> 4) & 0x0f];
        encoded[ENCODED_PREFIX.length() + i * 2 + 1] = HEX[digest[i] & 0x0f];
      }
      return new String(encoded);
    } catch (NoSuchAlgorithmException impossible) {
      throw new AssertionError("SHA-256 is unavailable", impossible);
    }
  }

  /**
   * Returns the report directory for a name, in the output directory. It first checks the real
   * target on the file system, as {@link #validateDirectory(String)} does.
   *
   * <p>The returned path keeps the output directory as the caller wrote it. So a relative output
   * directory stays relative.
   *
   * @param outputDirectory the output directory. It must not be {@code null}.
   * @param logicalName the name of the suite or the test.
   * @return the path of the report directory.
   * @throws NullPointerException when {@code outputDirectory} is {@code null}.
   * @throws TestNGException when TestNG cannot resolve the output directory, or when it is not a
   *     directory. Also when the target exists and is a symbolic link or not a directory. It is an
   *     {@link InspectionException} when TestNG cannot read the attributes of the target.
   */
  public static Path directory(@Nullable String outputDirectory, String logicalName) {
    String rootName = Objects.requireNonNull(outputDirectory, "report output directory");
    Path root = canonicalDirectory(rootName);
    Path target = root.resolve(component(logicalName));
    if (!target.startsWith(root)) {
      throw new TestNGException("Report path escapes its output directory");
    }
    validateDirectory(target);
    return path(rootName, logicalName);
  }

  /**
   * Returns the report directory for a name, in the output directory. It does not use the file
   * system.
   *
   * @param outputDirectory the output directory. It must not be {@code null}.
   * @param logicalName the name of the suite or the test.
   * @return the path of the report directory.
   * @throws NullPointerException when {@code outputDirectory} is {@code null}.
   */
  public static Path path(@Nullable String outputDirectory, String logicalName) {
    return Path.of(Objects.requireNonNull(outputDirectory, "report output directory"))
        .resolve(component(logicalName));
  }

  /**
   * Checks a report directory. It rejects a symbolic link, a special file, and a file that is not a
   * directory. A directory that does not exist passes, because the report writer creates it.
   *
   * @param directory the path of the report directory.
   * @throws TestNGException when the path is a symbolic link, a special file or not a directory. It
   *     is an {@link InspectionException} when TestNG cannot read the attributes of the path.
   */
  public static void validateDirectory(String directory) {
    validateDirectory(Path.of(directory));
  }

  private static void validateDirectory(Path directory) {
    try {
      BasicFileAttributes attributes =
          Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      if (attributes.isSymbolicLink()) {
        throw new TestNGException("Report directory is a symbolic link: " + directory);
      }
      // Windows can report a junction as a directory and as another file type at the same time.
      if (attributes.isOther() || !attributes.isDirectory()) {
        throw new TestNGException("Report directory is not a directory: " + directory);
      }
    } catch (NoSuchFileException missing) {
      // The report writer creates missing directories.
    } catch (IOException e) {
      throw new InspectionException("Cannot inspect report directory: " + directory, e);
    }
  }

  /**
   * Returns the path of an output directory after every symbolic link is resolved. Two paths that
   * lead to one directory give the same result. The directory does not have to exist: this method
   * then resolves the links of the nearest parent that exists.
   *
   * @param outputDirectory the output directory.
   * @return the absolute path of the directory.
   * @throws TestNGException when TestNG cannot resolve the directory, or when the path that exists
   *     is not a directory.
   */
  public static Path canonicalDirectory(String outputDirectory) {
    // Resolve the links before the ".." parts. Normalizing the text of the path first can give a
    // different root.
    Path root = Path.of(outputDirectory).toAbsolutePath();
    Path existing = root;
    Deque<Path> missing = new ArrayDeque<>();
    while (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
      Path parent = existing.getParent();
      if (parent == null) {
        throw new TestNGException("Cannot resolve report output root: " + root);
      }
      missing.addFirst(Objects.requireNonNull(existing.getFileName()));
      existing = parent;
    }
    try {
      Path canonical = existing.toRealPath();
      if (!Files.isDirectory(canonical)) {
        throw new TestNGException("Report output root is not a directory: " + canonical);
      }
      for (Path part : missing) {
        canonical = canonical.resolve(part);
      }
      // A missing part can be "." or "..". Remove them, or the result changes once the directory
      // exists.
      return canonical.normalize();
    } catch (IOException e) {
      throw new TestNGException("Cannot resolve report output root: " + root, e);
    }
  }

  /**
   * Tells whether a file can have a name on this system. For example, with the C locale the file
   * name encoding of the JVM is ASCII, so a name with an accent cannot be a file name.
   *
   * @param name the name.
   * @return {@code true} if a path can hold the name.
   */
  public static boolean isFileName(String name) {
    try {
      Path unused = Path.of(name);
      return true;
    } catch (InvalidPathException e) {
      return false;
    }
  }

  private static boolean isPlainComponent(String name) {
    if (name.isEmpty()
        || ".".equals(name)
        || "..".equals(name)
        || name.regionMatches(true, 0, ENCODED_PREFIX, 0, ENCODED_PREFIX.length())
        || name.endsWith(" ")
        || name.endsWith(".")
        || name.getBytes(StandardCharsets.UTF_8).length > MAX_PLAIN_BYTES
        || !Normalizer.isNormalized(name, Normalizer.Form.NFC)
        || !isFileName(name)) {
      return false;
    }
    String base = name.split("\\.", 2)[0].toUpperCase(Locale.ROOT);
    if ("CON".equals(base)
        || "PRN".equals(base)
        || "AUX".equals(base)
        || "NUL".equals(base)
        || base.matches("COM[1-9]")
        || base.matches("LPT[1-9]")) {
      return false;
    }
    for (int offset = 0; offset < name.length(); ) {
      int codePoint = name.codePointAt(offset);
      if (!(Character.isLetterOrDigit(codePoint)
          || codePoint == ' '
          || codePoint == '-'
          || codePoint == '_'
          || codePoint == '.'
          || codePoint == '('
          || codePoint == ')'
          || codePoint == '+'
          || codePoint == '@')) {
        return false;
      }
      offset += Character.charCount(codePoint);
    }
    return true;
  }
}
