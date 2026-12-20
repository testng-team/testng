package org.testng.xml;

import java.util.Arrays;
import java.util.Locale;
import org.testng.internal.RuntimeBehavior;
import org.testng.log4testng.Logger;

/**
 * How strictly TestNG checks a suite file against its grammar: the DTD that its doctype names, or
 * the TestNG schema. The {@code testng.xml.validation} system property selects the mode.
 *
 * <p>{@link #WARN} is the default. It reports violations and does not fail the run. Strict
 * validation can reject suite files that TestNG otherwise runs. For example, the DTD requires
 * {@code <groups>} to come first among the children of {@code <suite>}.
 *
 * <p>TestNG reads the property before each parse, not during one. {@code XMLParser} reads it to
 * decide <em>whether</em> the parser validates. {@code TestNGContentHandler} reads it when it is
 * created, to decide <em>how</em> it reports violations. So a change to the property takes effect
 * from the next parse. It has no effect on a parse that has already started.
 */
public enum XmlValidationMode {

  /** Do not validate at all. */
  OFF,

  /** Validate and report violations as warnings. The default. */
  WARN,

  /** Validate and fail on the first violation. */
  STRICT;

  private static final XmlValidationMode DEFAULT = WARN;

  /**
   * Tells whether this mode validates.
   *
   * @return false for {@link #OFF}, true otherwise
   */
  public boolean isValidating() {
    return this != OFF;
  }

  /**
   * Returns the mode that the {@code testng.xml.validation} system property names. The name can be
   * in any case, and spaces around it are ignored.
   *
   * @return the named mode, or {@link #WARN} when the property is not set or is blank. For an
   *     unknown name, it also returns {@link #WARN}, and logs a warning.
   */
  public static XmlValidationMode current() {
    String requested = RuntimeBehavior.getXmlValidationMode();
    if (requested == null || requested.trim().isEmpty()) {
      return DEFAULT;
    }
    try {
      return valueOf(requested.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      Logger.getLogger(XmlValidationMode.class)
          .warn(
              "Unknown value ["
                  + requested
                  + "] for the system property ["
                  + RuntimeBehavior.XML_VALIDATION_MODE
                  + "]. Expected one of "
                  + Arrays.toString(values())
                  + ". Falling back to ["
                  + DEFAULT
                  + "].");
      return DEFAULT;
    }
  }
}
