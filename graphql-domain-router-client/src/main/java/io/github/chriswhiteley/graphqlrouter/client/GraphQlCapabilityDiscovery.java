package io.github.chriswhiteley.graphqlrouter.client;

import io.github.chriswhiteley.eventrouter.EventDispatcher;
import io.github.chriswhiteley.eventrouter.EventHandler;
import io.github.chriswhiteley.eventrouter.NamedEvent;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import io.github.chriswhiteley.graphqlrouter.internal.RepeatingTask;

import java.time.Duration;
import java.util.Objects;

/** Client-side discovery requests repeat until underlying Event Router routes have converged. */
public final class GraphQlCapabilityDiscovery implements AutoCloseable {
    private final EventDispatcher dispatcher;
    private final RepeatingTask refresh;

    public GraphQlCapabilityDiscovery(EventDispatcher dispatcher, Duration interval) {
        this.dispatcher = Objects.requireNonNull(dispatcher);
        refresh = new RepeatingTask("graphql-capability-discovery", interval);
    }

    public void requestNow() {
        dispatcher.dispatchEvent(new NamedEvent(GraphQlEvents.CAPABILITIES_REQUESTED));
    }

    @EventHandler(name = "onStartup")
    public void start() { refresh.start(this::requestNow); }

    @Override @EventHandler(name = "onShutdown")
    public void close() { refresh.close(); }
}
