package org.testng.script.samples;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.annotations.Test;

public class Issue1668Sample {
  @Test
  public void testMethod() {
    assertThat(true).isTrue();
  }
}
