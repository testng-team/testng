package consumer;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.reactivestreams.Publisher;
import org.reactivestreams.example.unicast.NumberIterablePublisher;
import org.reactivestreams.tck.PublisherVerification;
import org.reactivestreams.tck.TestEnvironment;
import org.testng.annotations.AfterClass;
import org.testng.annotations.Test;

@Test
public class KitTest extends PublisherVerification<Integer> {
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public KitTest() {
        super(new TestEnvironment());
    }

    @AfterClass
    public void stop() {
        executor.shutdown();
    }

    @Override
    public Publisher<Integer> createPublisher(long elements) {
        return new NumberIterablePublisher(0, (int) elements, executor);
    }

    @Override
    public Publisher<Integer> createFailedPublisher() {
        return null;
    }

    @Override
    public long maxElementsFromPublisher() {
        return 1000;
    }
}
