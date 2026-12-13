package io.github.chriswhiteley.graphqlrouter.micronaut;

import graphql.GraphQL;
import graphql.schema.idl.*;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.register.data.EventsHandledByService;
import io.github.chriswhiteley.graphqlrouter.client.*;
import io.github.chriswhiteley.graphqlrouter.server.*;
import io.github.chriswhiteley.messaging.*;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.*;
import jakarta.inject.Singleton;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class GraphQlFactoryTest {
    Map<String, Object> config(boolean client, boolean provider) {
        return Map.of("graphql-domain-router.enabled", true, "graphql-domain-router.client.enabled", client,
                "event-router.service.id", "factory-test", "event-router.service.domain", "commerce",
                "test.provider", provider);
    }
    @Test void clientRoleWiresDiscoveryAndExecutorWithoutProviderEngine() {
        try (var context = ApplicationContext.run(config(true, false), "graphql-wiring-test")) {
            assertNotNull(context.getBean(GraphQlClient.class));
            assertNotNull(context.getBean(GraphQlCapabilityRegistry.class));
            assertNotNull(context.getBean(GraphQlCapabilityDiscovery.class));
            assertTrue(context.getBean(EventHandlers.class).getGlobalEventsHandled().contains(
                    io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents.EXECUTION_REPLIED));
            assertFalse(context.containsBean(GraphQlServer.class));
            assertFalse(context.containsBean(GraphQlCapabilityAdvertiser.class));
            context.getBean(GraphQlClient.class).close();
        }
    }
    @Test void providerRoleWiresEngineAndAdvertiserWithoutClientRole() {
        try (var context = ApplicationContext.run(config(false, true), "graphql-wiring-test")) {
            assertNotNull(context.getBean(GraphQlServer.class));
            assertNotNull(context.getBean(GraphQlCapabilityAdvertiser.class));
            assertTrue(context.getBean(EventHandlers.class).getGlobalEventsHandled().contains(
                    io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents.EXECUTION_REQUESTED));
            assertFalse(context.containsBean(GraphQlClient.class));
        }
    }
    @Factory @Requires(env = "graphql-wiring-test")
    static class TestTransport {
        @Singleton Producer<RemoteServiceEvent> events() { return ignored -> {}; }
        @Singleton Producer<EventsHandledByService> registrations() { return ignored -> {}; }
        @Singleton ClosableConsumer<NamedEvent> incoming() { return new EmptyConsumer<>(); }
        @Singleton ClosableConsumer<EventsHandledByService> announcements() { return new EmptyConsumer<>(); }
        @Singleton @Requires(property = "test.provider", value = "true")
        GraphQL engine() {
            var wiring = RuntimeWiring.newRuntimeWiring().type("Query", type -> type.dataFetcher("ping", env -> "pong")).build();
            return GraphQL.newGraphQL(new SchemaGenerator().makeExecutableSchema(new SchemaParser().parse("type Query { ping: String }"), wiring)).build();
        }
    }
    static class EmptyConsumer<T> implements ClosableConsumer<T> {
        final LinkedBlockingQueue<T> empty = new LinkedBlockingQueue<>();
        public Optional<T> consume(Duration timeout) {
            try { return Optional.ofNullable(empty.poll(timeout.toMillis(), TimeUnit.MILLISECONDS)); }
            catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return Optional.empty(); }
        }
        public void close() {}
    }
}
