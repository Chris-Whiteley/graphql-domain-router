package io.github.chriswhiteley.graphqlrouter.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Lifecycle-managed retry/refresh loop. One failed refresh must not stop later attempts. */
public final class RepeatingTask implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(RepeatingTask.class);
    private final String name;
    private final Duration interval;
    private ScheduledExecutorService executor;
    private boolean closed;

    public RepeatingTask(String name, Duration interval) {
        this.name = name;
        this.interval = Objects.requireNonNull(interval);
        if (interval.toMillis() < 1) throw new IllegalArgumentException("Refresh interval must be positive");
    }

    public synchronized void start(Runnable action) {
        if (closed) throw new IllegalStateException("Component already closed");
        if (executor != null) return;
        executor = Executors.newSingleThreadScheduledExecutor(task -> {
            var thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleWithFixedDelay(() -> {
            try {
                action.run();
            } catch (Exception failure) {
                LOG.warn("{} refresh failed; will retry", name, failure);
            }
        }, 0, interval.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override public synchronized void close() {
        closed = true;
        if (executor != null) executor.shutdownNow();
    }
}
