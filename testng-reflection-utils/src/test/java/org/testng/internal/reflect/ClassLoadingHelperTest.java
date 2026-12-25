package org.testng.internal.reflect;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

  @Test
  public void aPathCanBeShorterThanTheRootOfThePathBefore() {
    Map<String, Class<?>> classes = Map.of("com.foo.A", String.class, "B", Integer.class);

    assertThat(ClassLoadingHelper.loadClassOfFile("/java/classes/com/foo/A.class", classes::get))
        .isEqualTo(String.class);
    assertThat(ClassLoadingHelper.loadClassOfFile("B.class", classes::get))
        .isEqualTo(Integer.class);
  }

  @Test
  public void aPathGivesTheSameClassWhateverTheCallsBefore() {
    Map<String, Class<?>> classes = Map.of("foo.A", String.class, "com.foo.A", Integer.class);
    ClassLoadingHelper.loadClassOfFile("/x/com/foo/B.class", Map.of("com.foo.B", Long.class)::get);

    assertThat(ClassLoadingHelper.loadClassOfFile("/x/com/foo/A.class", classes::get))
        .isEqualTo(String.class);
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
