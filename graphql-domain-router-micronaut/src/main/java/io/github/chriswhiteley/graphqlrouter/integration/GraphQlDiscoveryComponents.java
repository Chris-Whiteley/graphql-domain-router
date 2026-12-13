package io.github.chriswhiteley.graphqlrouter.integration;

import graphql.schema.GraphQLSchema;
import io.github.chriswhiteley.eventrouter.Domain;
import io.github.chriswhiteley.eventrouter.EventDispatcher;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlCapabilities;
import io.github.chriswhiteley.graphqlrouter.client.GraphQlCapabilityRegistry;
import io.github.chriswhiteley.graphqlrouter.client.GraphQlCapabilityDiscovery;
import io.github.chriswhiteley.graphqlrouter.server.GraphQlCapabilityAdvertiser;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Framework-neutral assembly; expose eventHandlerBeans through Event Router's BeanSupplier/DI. */
public final class GraphQlDiscoveryComponents implements AutoCloseable {
    private final GraphQlCapabilityRegistry registry;
    private final GraphQlCapabilityDiscovery discovery;
    private final GraphQlCapabilityAdvertiser advertiser;

    public static GraphQlDiscoveryComponents client(Domain configuredDomain, EventDispatcher dispatcher,
                                                    Predicate<GraphQlCapabilities> acceptedSchema) {
        return new GraphQlDiscoveryComponents(configuredDomain, dispatcher, acceptedSchema, null, null);
    }

    public static GraphQlDiscoveryComponents provider(Domain configuredDomain, EventDispatcher dispatcher,
                                                      Predicate<GraphQlCapabilities> acceptedSchema,
                                                      Supplier<GraphQLSchema> schema, Supplier<String> version) {
        return new GraphQlDiscoveryComponents(configuredDomain, dispatcher, acceptedSchema,
                java.util.Objects.requireNonNull(schema), java.util.Objects.requireNonNull(version));
    }

    private GraphQlDiscoveryComponents(Domain domain, EventDispatcher dispatcher,
                                       Predicate<GraphQlCapabilities> acceptedSchema,
                                       Supplier<GraphQLSchema> schema, Supplier<String> version) {
        var inspector = new GraphQlSchemaInspector();
        var clock = Clock.systemUTC();
        registry = new GraphQlCapabilityRegistry(domain, clock, inspector, acceptedSchema);
        discovery = new GraphQlCapabilityDiscovery(dispatcher, Duration.ofSeconds(30));
        advertiser = schema == null ? null : new GraphQlCapabilityAdvertiser(schema, version,
                inspector, dispatcher, clock, Duration.ofSeconds(30), Duration.ofSeconds(90));
    }

    public GraphQlCapabilityRegistry registry() { return registry; }
    public GraphQlCapabilityDiscovery discovery() { return discovery; }
    public Optional<GraphQlCapabilityAdvertiser> advertiser() { return Optional.ofNullable(advertiser); }
    public List<Object> eventHandlerBeans() {
        return advertiser == null ? List.of(registry, discovery) : List.of(registry, discovery, advertiser);
    }
    @Override public void close() {
        discovery.close();
        if (advertiser != null) advertiser.close();
    }
}
