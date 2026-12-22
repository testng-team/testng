package testng.osgi.consumer;

import com.google.inject.AbstractModule;
import jakarta.inject.Inject;
import org.testng.annotations.Guice;
import org.testng.annotations.Test;

/** A test class that Guice creates, with a field that uses the annotation of jakarta.inject. */
@Guice(modules = GuiceSampleTest.Module.class)
public class GuiceSampleTest {

  @Inject private String value;

  @Test
  public void theFieldIsInjected() {
    if (!"from the module".equals(value)) {
      throw new IllegalStateException("Guice injected " + value);
    }
  }

  public static class Module extends AbstractModule {
    @Override
    protected void configure() {
      bind(String.class).toInstance("from the module");
    }
  }
}
