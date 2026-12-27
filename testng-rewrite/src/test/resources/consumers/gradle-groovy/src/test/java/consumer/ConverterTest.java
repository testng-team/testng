package consumer;

import java.nio.file.Files;
import java.nio.file.Path;
import org.testng.Assert;
import org.testng.Converter;
import org.testng.annotations.Test;

public class ConverterTest {
    @Test
    public void theConverterWritesYaml() throws Exception {
        Path directory = Files.createTempDirectory("converter");
        Path suite = directory.resolve("suite.xml");
        Files.writeString(
                suite,
                "<suite name=\"Converted\"><test name=\"Test\"><classes>"
                        + "<class name=\"consumer.ConverterTest\"/></classes></test></suite>");
        Converter.main(new String[] {"-d", directory.toString(), suite.toString()});
        Assert.assertTrue(
                Files.readString(directory.resolve("suite.yaml")).contains("name: Converted"));
    }
}
