package org.testng.internal.reflect;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.testng.annotations.Test;

public class ClassLoadingHelperTest {

  @Test
  public void loadClassStopsAtTheFirstClassLoaderThatFindsTheClass() {
    List<String> calls = new ArrayList<>();
    List<Throwable> errors = new ArrayList<>();
    NoClassDefFoundError linkage = new NoClassDefFoundError("first");
    ClassNotFoundException missing = new ClassNotFoundException("second");

    Class<?> found =
        ClassLoadingHelper.loadClass(
            "com.foo.A",
            List.of(
                new ControlledLoader(
                    () -> {
                      calls.add("first");
                      throw linkage;
                    }),
                new ControlledLoader(
                    () -> {
                      calls.add("second");
                      throw missing;
                    }),
                new ControlledLoader(
                    () -> {
                      calls.add("third");
                      return String.class;
                    }),
                new ControlledLoader(
                    () -> {
                      calls.add("fourth");
                      return Integer.class;
                    })),
            errors::add);

    assertThat(found).isEqualTo(String.class);
    assertThat(calls).containsExactly("first", "second", "third");
    assertThat(errors).containsExactly(linkage, missing);
  }

  private interface Lookup {
    Class<?> load() throws ClassNotFoundException;
  }

  private static final class ControlledLoader extends ClassLoader {
    private final Lookup lookup;

    private ControlledLoader(Lookup lookup) {
      super(null);
      this.lookup = lookup;
    }

    @Override
    public Class<?> loadClass(String name) throws ClassNotFoundException {
      return lookup.load();
    }
  }
}
