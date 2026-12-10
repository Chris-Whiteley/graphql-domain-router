package io.github.chriswhiteley.graphqlrouter.example;

import graphql.schema.idl.SchemaParser;
import graphql.schema.idl.UnExecutableSchemaGenerator;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.GlobalHandler;
import io.github.chriswhiteley.graphqlrouter.QueryScope;
import io.github.chriswhiteley.graphqlrouter.integration.GraphQlDiscoveryComponents;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Runnable discovery demonstration. In-memory serialized transport; no Kafka broker required. */
public final class CapabilityDiscoveryExample {
    private CapabilityDiscoveryExample() {}

    public static void main(String[] args) {
        try (var network = new Network()) {
            var client = network.client("global-client", "commerce");
            network.provider("customers-uk", "commerce.uk");
            network.provider("customers-us", "commerce.us");
            network.connectKnownHandlers();
            client.components.discovery().requestNow();
            var registry = client.components.registry();
            var all = registry.plan(QueryScope.resolve(client.domain, Optional.empty()), "customerSearch", "v1");
            var us = registry.plan(QueryScope.resolve(client.domain, Optional.of(new Domain("commerce.us"))),
                    "customerSearch", "v1");
            System.out.println("commerce customerSearch recipients: " + all.targets());
            System.out.println("commerce.us customerSearch recipients: " + us.targets());
            if (all.expectedOutcomes() != 2 || us.expectedOutcomes() != 1) {
                throw new IllegalStateException("Discovery example did not find the expected providers");
            }
        }
    }

    /** Small test transport: every cross-node message uses the real Event Router wire codec. */
    public static final class Network implements AutoCloseable {
        private final List<Node> nodes = new ArrayList<>();
        public Node client(String id, String domain) { return add(id, domain, false); }
        public Node provider(String id, String domain) { return add(id, domain, true); }

        private Node add(String id, String domain, boolean provider) {
            var node = new Node(id, new Domain(domain));
            var schema = UnExecutableSchemaGenerator.makeUnExecutableSchema(new SchemaParser().parse(
                    "type Query { customerSearch(term: String!): [String!]! } "
                            + "type Mutation { updateCustomer(id: ID!): Boolean }"));
            node.components = provider
                    ? GraphQlDiscoveryComponents.provider(node.domain, node.dispatcher,
                            capability -> capability.schemaVersion().equals("v1"), () -> schema, () -> "v1")
                    : GraphQlDiscoveryComponents.client(node.domain, node.dispatcher,
                            capability -> capability.schemaVersion().equals("v1"));
            node.handlers.init(node.components::eventHandlerBeans);
            nodes.add(node);
            return node;
        }

        /** Stands in for the transport-specific HandlersRegistrar's discovered routes. */
        public void connectKnownHandlers() {
            for (var from : nodes) for (var to : nodes) {
                if (from == to || !from.domain.isInSameBranch(to.domain)) continue;
                for (var name : to.handlers.getGlobalEventsHandled()) {
                    from.handlers.add(name, GlobalHandler.builder().fromServiceId(from.id)
                            .fromDomain(from.domain.value()).toServiceId(to.id)
                            .remoteServicesDomain(to.domain.value()).publisher(message -> {
                                try {
                                    var decoded = NamedEvent.decode(message.getEvent().encode());
                                    if (decoded == null) throw new IllegalStateException("Wire decode failed");
                                    to.dispatcher.dispatchGlobalEventLocally(decoded);
                                    if (decoded.getName().equals(io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents.CAPABILITIES_ADVERTISED)) {
                                        to.firstAdvertisement.complete(null);
                                    }
                                } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
                                    throw new IllegalStateException(failure);
                                }
                            }).build());
                }
            }
        }

        @Override public void close() { nodes.forEach(Node::stop); }
    }

    public static final class Node {
        private final String id;
        public final Domain domain;
        private final EventHandlers handlers;
        private final EventDispatcher dispatcher;
        public GraphQlDiscoveryComponents components;
        public final java.util.concurrent.CompletableFuture<Void> firstAdvertisement = new java.util.concurrent.CompletableFuture<>();

        public void start() { new Startup(handlers, components::eventHandlerBeans, dispatcher).start(); }
        public void stop() {
            dispatcher.dispatchEvent(new NamedEvent("onShutdown"));
            components.close();
        }

        private Node(String id, Domain domain) {
            this.id = id;
            this.domain = domain;
            // Synchronous local dispatch makes this example deterministic. Applications
            // retain their own configured LocalHandlerFactory, normally ThreadLocalHandlerFactory.
            handlers = new EventHandlers(endpoint -> new LocalHandler(endpoint.getBean(), endpoint.getMethod(),
                    endpoint.getMethod().getParameterCount()) {
                public <E extends NamedEvent> void handle(E event) { invoke(event); }
                public Set<Class<? extends NamedEvent>> events() { return Set.of(NamedEvent.class); }
            });
            dispatcher = new EventDispatcher(handlers);
        }
    }
}
