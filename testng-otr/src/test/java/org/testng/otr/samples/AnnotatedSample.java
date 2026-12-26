package org.testng.otr.samples;

import org.testng.annotations.Listeners;
import org.testng.annotations.Test;
import org.testng.otr.OpenTestReportListener;

/** Registers the listener with an annotation. */
@Listeners(OpenTestReportListener.class)
public class AnnotatedSample {

  @Test
  public void passes() {}
}
