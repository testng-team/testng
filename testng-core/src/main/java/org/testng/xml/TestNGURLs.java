package org.testng.xml;

import java.net.URL;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class TestNGURLs {

  private TestNGURLs() {}

  private static final List<String> DOMAINS = Arrays.asList("beust.com", "testng.org");

  static boolean isDTDDomainInternallyKnownToTestNG(URL url) {
    return DOMAINS.contains(url.getHost().toLowerCase(Locale.ROOT));
  }
}
