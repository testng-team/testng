package org.testng.reporters.snapshot;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** A parameter whose text is HTML markup, including inside an array element. */
public class HtmlParameterSample {

  @DataProvider(name = "html")
  public static Object[][] html() {
    return new Object[][] {{"<b>bold</b>", new String[] {"<i>italic</i>"}}};
  }

  @Test(dataProvider = "html")
  public void report(String markup, String[] markupInArray) {}
}
