package test.guice.jitbinding;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.AbstractModule;
import jakarta.inject.Inject;
import org.testng.annotations.Guice;
import org.testng.annotations.Test;

@Guice(modules = SecondModuleSample.SecondModule.class)
public class SecondModuleSample {
  static class SecondModule extends AbstractModule {
    @Override
    protected void configure() {
      bind(String.class).toInstance("Hello");
    }
  }

  @Inject String value;

  @Test
  public void testInject() {
    assertThat(value).isEqualTo("Hello");
  }
}
