package io.github.chriswhiteley.graphqlrouter.discovery;

import graphql.schema.GraphQLSchema;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.function.Supplier;

/** Provider-side adapter: inspect the current schema and advertise a full leased snapshot. */
public final class GraphQlCapabilityAdvertiser implements AutoCloseable {
    private final Domain configuredDomain;
    private final Supplier<GraphQLSchema> schema;
    private final Supplier<String> schemaVersion;
    private final GraphQlSchemaInspector inspector;
    private final EventDispatcher dispatcher;
    private final Clock clock;
    private final Duration lease;
    private final RepeatingTask refresh;
    private long lastTimestamp = -1;

    public GraphQlCapabilityAdvertiser(Domain configuredDomain, Supplier<GraphQLSchema> schema,
                                       Supplier<String> schemaVersion, GraphQlSchemaInspector inspector,
                                       EventDispatcher dispatcher, Clock clock, Duration interval, Duration lease) {
        this.configuredDomain = Objects.requireNonNull(configuredDomain);
        this.schema = Objects.requireNonNull(schema);
        this.schemaVersion = Objects.requireNonNull(schemaVersion);
        this.inspector = Objects.requireNonNull(inspector);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.clock = Objects.requireNonNull(clock);
        this.lease = Objects.requireNonNull(lease);
        if (lease.toMillis() <= interval.toMillis()
                || lease.toMillis() > io.github.chriswhiteley.graphqlrouter.contracts.GraphQlCapabilities.MAX_LEASE_MILLIS) {
            throw new IllegalArgumentException("Lease must exceed refresh interval and be at most five minutes");
        }
        refresh = new RepeatingTask("graphql-capability-advertiser", interval);
    }

    @EventHandler(name = "onStartup")
    public void start() { refresh.start(this::advertiseNow); }

    @EventHandler(name = GraphQlEvents.CAPABILITIES_REQUESTED, access = Access.GLOBAL)
    public void onCapabilitiesRequested(GlobalEvent<?> request) {
        if (request.getFromDomain() == null
                || !configuredDomain.isInSameBranch(new Domain(request.getFromDomain()))) return;
        advertiseNow();
    }

    /** Also usable after a schema reload; the next refresh re-inspects the schema anyway. */
    public synchronized void advertiseNow() {
        var timestamp = Math.max(clock.millis(), Math.addExact(lastTimestamp, 1));
        var capabilities = inspector.inspect(schema.get(), schemaVersion.get(), timestamp, lease);
        lastTimestamp = timestamp;
        dispatcher.dispatchEvent(new Event<>(GraphQlEvents.CAPABILITIES_ADVERTISED, capabilities));
    }

    @Override @EventHandler(name = "onShutdown")
    public void close() { refresh.close(); }
}
