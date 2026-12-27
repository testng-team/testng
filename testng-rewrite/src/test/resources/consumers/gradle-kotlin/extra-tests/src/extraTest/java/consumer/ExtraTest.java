package consumer;

import org.testng.Assert;
import org.testng.annotations.Test;

public class ExtraTest {
    @Test
    public void theOtherSourceSetHasItsDependencies() throws Exception {
        Assert.assertNotNull(Class.forName("org.yaml.snakeyaml.Yaml"));
    }
}
