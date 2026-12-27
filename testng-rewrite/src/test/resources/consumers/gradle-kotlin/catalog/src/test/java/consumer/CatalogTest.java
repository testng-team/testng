package consumer;

import org.elasticsearch.common.collect.List;
import org.testng.Assert;
import org.testng.annotations.Test;

public class CatalogTest {
    @Test
    public void theOtherLibraryKeepsItsVersion() {
        Assert.assertEquals(List.of("a").size(), 1);
    }
}
