package io.github.chriswhiteley.graphqlrouter.internal;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
class RepeatingTaskTest {
    @Test void lifecycleRetriesFailedRefreshAndCloseStopsTask() throws Exception {
        var calls = new AtomicInteger();
        var retried = new CountDownLatch(1);
        var task = new RepeatingTask("test-capability-refresh", Duration.ofMillis(10));
        task.start(() -> {
            if (calls.incrementAndGet() == 1) throw new IllegalStateException("transient startup failure");
            retried.countDown();
        });
        try {
            assertTrue(retried.await(2, TimeUnit.SECONDS));
            task.start(() -> fail("Starting twice must not replace or add a task"));
        } finally { task.close(); }
        assertThrows(IllegalStateException.class, () -> task.start(() -> {}));
    }
}
