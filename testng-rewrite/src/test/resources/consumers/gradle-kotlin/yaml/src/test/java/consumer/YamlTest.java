package consumer;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.testng.Assert;
import org.testng.annotations.Test;
import org.testng.internal.YamlParser;
import org.testng.xml.XmlSuite;

public class YamlTest {
    @Test
    public void theParserReadsASuite() {
        String yaml = "name: Suite\ntests:\n  - name: Test\n";
        XmlSuite suite =
                new YamlParser()
                        .parse(
                                "suite.yaml",
                                new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)),
                                false);
        Assert.assertEquals(suite.getName(), "Suite");
    }
}
