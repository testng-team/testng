package consumer;

import com.beust.jcommander.Parameter;
import org.testng.annotations.Test;

public class LibraryParametersTest {

  @Parameter(names = "-name")
  public String name;

  @Test
  public void theTypeIsThere() throws Exception {
    Parameter parameter = getClass().getField("name").getAnnotation(Parameter.class);
    if (!parameter.names()[0].equals("-name")) {
      throw new IllegalStateException(parameter.toString());
    }
  }
}
