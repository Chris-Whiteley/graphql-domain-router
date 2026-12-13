package io.github.chriswhiteley.graphqlrouter.micronaut;

import graphql.GraphQL;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.micronaut.EventRouterServiceConfiguration;
import io.github.chriswhiteley.graphqlrouter.client.*;
import io.github.chriswhiteley.graphqlrouter.server.*;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import io.micronaut.context.annotation.*;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;

/** Opt-in application wiring. A GraphQL engine bean makes the application a provider. */
@Factory
@Requires(property = "graphql-domain-router.enabled", value = "true")
public class GraphQlRouterFactory {
    @Singleton
    GraphQlSchemaInspector inspector() { return new GraphQlSchemaInspector(); }

    @Singleton @Requires(property = "graphql-domain-router.client.enabled", value = "true")
    GraphQlCapabilityRegistry registry(EventRouterServiceConfiguration config, GraphQlSchemaInspector inspector,
                                      @Value("${graphql-domain-router.schema-version:v1}") String version) {
        return new GraphQlCapabilityRegistry(new Domain(config.getDomain()), Clock.systemUTC(), inspector,
                capability -> capability.schemaVersion().equals(version));
    }

    @Singleton @Bean(preDestroy = "close")
    @Requires(property = "graphql-domain-router.client.enabled", value = "true")
    GraphQlCapabilityDiscovery discovery(EventDispatcher dispatcher,
                                         @Value("${graphql-domain-router.refresh-interval:30s}") Duration interval) {
        return new GraphQlCapabilityDiscovery(dispatcher, interval);
    }

    @Singleton @Bean(preDestroy = "close")
    @Requires(property = "graphql-domain-router.client.enabled", value = "true")
    GraphQlClient client(GraphQlCapabilityRegistry registry, EventRouterServiceConfiguration config, EventDispatcher dispatcher) {
        return new GraphQlClient(registry, new Domain(config.getDomain()), dispatcher, Clock.systemUTC());
    }

    @Singleton @Bean(preDestroy = "close") @Requires(beans = GraphQL.class)
    GraphQlCapabilityAdvertiser advertiser(GraphQL graphQL, GraphQlSchemaInspector inspector, EventDispatcher dispatcher,
                                           @Value("${graphql-domain-router.schema-version:v1}") String version,
                                           @Value("${graphql-domain-router.refresh-interval:30s}") Duration interval,
                                           @Value("${graphql-domain-router.lease:90s}") Duration lease) {
        return new GraphQlCapabilityAdvertiser(graphQL::getGraphQLSchema, () -> version, inspector,
                dispatcher, Clock.systemUTC(), interval, lease);
    }

    @Singleton @Bean(preDestroy = "close") @Requires(beans = GraphQL.class)
    GraphQlServer server(GraphQL graphQL, EventDispatcher dispatcher, GraphQlSchemaInspector inspector) {
        return new GraphQlServer(() -> graphQL, dispatcher, Clock.systemUTC(), inspector);
    }
}
