package org.testng.cli.jcommander;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.Parameter;
import com.beust.jcommander.ParameterDescription;
import com.beust.jcommander.ParameterException;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Parses a command line that can name argument files, such as {@code @command.txt}.
 *
 * <p>JCommander 3 splits a line of such a file only at the first whitespace, so it reads {@code -d
 * test-output testng.xml} as two arguments. TestNG documents that line as three arguments. This
 * class therefore replaces the argument files by their content, and JCommander does not see them.
 */
final class ArgumentFiles {

  private ArgumentFiles() {}

  /**
   * Replaces the argument files by their content, then parses the command line.
   *
   * @param commander the parser, which already knows the options.
   * @param argv the command line.
   * @throws ParameterException when a file is not readable, or the command line is not valid.
   */
  static void parse(JCommander commander, String... argv) {
    commander.setExpandAtSign(false);
    commander.parse(expand(argv, optionsWithValue(commander)));
  }

  private static String[] expand(String[] argv, Set<String> optionsWithValue) {
    List<String> result = new ArrayList<>();
    Deque<String> remaining = new ArrayDeque<>(List.of(argv));
    boolean onlySuiteFiles = false;
    while (!remaining.isEmpty()) {
      String arg = remaining.pop();
      if (arg.startsWith("@")) {
        // Pushed back rather than added, because a file can name another file.
        List<String> content = read(arg.substring(1));
        Collections.reverse(content);
        content.forEach(remaining::push);
        continue;
      }
      result.add(arg);
      String name = withoutQuotes(arg);
      onlySuiteFiles |= "--".equals(name);
      // The value of an option can start with @, as in "-groups @smoke".
      if (!onlySuiteFiles && optionsWithValue.contains(name) && !remaining.isEmpty()) {
        result.add(remaining.pop());
      }
    }
    return result.toArray(new String[0]);
  }

  /** JCommander accepts an option name in double quotes, such as {@code "-groups"}. */
  private static String withoutQuotes(String arg) {
    String name = arg.trim();
    boolean quoted = name.length() > 1 && name.startsWith("\"") && name.endsWith("\"");
    return quoted ? name.substring(1, name.length() - 1) : name;
  }

  /** Every option takes one value, except a boolean option that does not declare an arity. */
  private static Set<String> optionsWithValue(JCommander commander) {
    Set<String> names = new HashSet<>();
    for (ParameterDescription description : commander.getParameters()) {
      Parameter parameter = description.getParameterAnnotation();
      Class<?> type = description.getParameterized().getType();
      boolean flag = type == boolean.class || type == Boolean.class;
      if (!flag || parameter.arity() == 1) {
        Collections.addAll(names, parameter.names());
      }
    }
    return names;
  }

  private static List<String> read(String fileName) {
    List<String> arguments = new ArrayList<>();
    try {
      for (String line : Files.readAllLines(Path.of(fileName), Charset.defaultCharset())) {
        String content = line.strip();
        if (!content.isEmpty() && !content.startsWith("#")) {
          Collections.addAll(arguments, content.split("\\s+"));
        }
      }
    } catch (IOException e) {
      throw new ParameterException("Could not read file " + fileName + ": " + e, e);
    }
    return arguments;
  }
}
