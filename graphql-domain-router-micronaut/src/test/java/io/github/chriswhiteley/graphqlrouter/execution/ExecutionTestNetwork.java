package io.github.chriswhiteley.graphqlrouter.execution;

import graphql.GraphQL;
import graphql.schema.idl.*;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.GlobalHandler;
import io.github.chriswhiteley.graphqlrouter.client.*;
import io.github.chriswhiteley.graphqlrouter.server.*;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

final class ExecutionTestNetwork implements AutoCloseable {
    static final String SDL = """
        type Query {
          greeting(who: String!): String!
          optional(value: String): String
          fail: String!
          slow: String
        }
        type Mutation { touch: String }
        """;
    final List<Node> nodes = new CopyOnWriteArrayList<>();
    final List<ExecutionRequest> requests = new CopyOnWriteArrayList<>();
    final BlockingQueue<ExecutionReply> replies = new LinkedBlockingQueue<>();
    volatile Predicate<GlobalEvent<?>> dropReply = ignored -> false;
    volatile boolean duplicateReplies;
    final Node gateway = new Node("gateway", "commerce", false);

    ExecutionTestNetwork() { nodes.add(gateway); }
    Node provider(String id, String domain) {
        var node = new Node(id, domain, true); nodes.add(node); return node;
    }
    void connectAndAdvertise() {
        for (var from : nodes) for (var to : nodes) {
            if (from == to || !from.domain.isInSameBranch(to.domain)) continue;
            for (var name : to.handlers.getGlobalEventsHandled()) {
                from.handlers.add(name, GlobalHandler.builder().fromServiceId(from.id).fromDomain(from.domain.value())
                        .toServiceId(to.id).remoteServicesDomain(to.domain.value()).publisher(message -> {
                            try {
                                var decoded = (GlobalEvent<?>) NamedEvent.decode(message.getEvent().encode());
                                if (name.equals(GraphQlEvents.EXECUTION_REQUESTED)) requests.add((ExecutionRequest) decoded.getSource());
                                if (name.equals(GraphQlEvents.EXECUTION_REPLIED)) {
                                    replies.add((ExecutionReply) decoded.getSource());
                                    if (dropReply.test(decoded)) return;
                                }
                                to.dispatcher.dispatchGlobalEventLocally(decoded);
                                if (duplicateReplies && name.equals(GraphQlEvents.EXECUTION_REPLIED))
                                    to.dispatcher.dispatchGlobalEventLocally(decoded);
                            } catch (Exception failure) { throw new IllegalStateException(failure); }
                        }).build());
            }
        }
        nodes.stream().filter(node -> node.advertiser != null).forEach(node -> node.advertiser.advertiseNow());
    }
    @Override public void close() { nodes.forEach(Node::close); }

    final class Node implements AutoCloseable {
        final String id;
        final Domain domain;
        final EventHandlers handlers;
        final EventDispatcher dispatcher;
        final GraphQlCapabilityRegistry registry;
        final GraphQlClient client;
        final GraphQlServer server;
        final GraphQlCapabilityAdvertiser advertiser;
        final CompletableFuture<String> slow = new CompletableFuture<>();
        final AtomicInteger mutationCalls = new AtomicInteger();
        final GraphQL graphQL;
        Node(String id, String domainName, boolean provider) {
            this.id = id; domain = new Domain(domainName);
            handlers = new EventHandlers(endpoint -> new LocalHandler(endpoint.getBean(), endpoint.getMethod(), endpoint.getMethod().getParameterCount()) {
                public <E extends NamedEvent> void handle(E event) { invoke(event); }
                public Set<Class<? extends NamedEvent>> events() { return Set.of(NamedEvent.class); }
            });
            dispatcher = new EventDispatcher(handlers);
            var inspector = new GraphQlSchemaInspector();
            registry = new GraphQlCapabilityRegistry(domain, Clock.systemUTC(), inspector, cap -> cap.schemaVersion().equals("v1"));
            client = new GraphQlClient(registry, domain, dispatcher, Clock.systemUTC());
            var wiring = RuntimeWiring.newRuntimeWiring().type("Query", type -> type
                    .dataFetcher("greeting", env -> id + ":" + env.getArgument("who"))
                    .dataFetcher("optional", env -> env.getArgument("value"))
                    .dataFetcher("fail", env -> { throw new IllegalStateException("Resolver failed"); })
                    .dataFetcher("slow", env -> slow))
                    .type("Mutation", type -> type.dataFetcher("touch", env -> { mutationCalls.incrementAndGet(); return "touched"; })).build();
            graphQL = GraphQL.newGraphQL(new SchemaGenerator().makeExecutableSchema(new SchemaParser().parse(SDL), wiring)).build();
            advertiser = provider ? new GraphQlCapabilityAdvertiser(graphQL::getGraphQLSchema, () -> "v1", inspector,
                    dispatcher, Clock.systemUTC(), Duration.ofSeconds(30), Duration.ofSeconds(90)) : null;
            server = provider ? new GraphQlServer(() -> graphQL, dispatcher, Clock.systemUTC(), inspector) : null;
            var beans = new ArrayList<Object>(List.of(registry, client));
            if (provider) beans.addAll(List.of(advertiser, server));
            handlers.init(() -> beans);
        }
        String schemaHash() {
            return new GraphQlSchemaInspector().inspect(graphQL.getGraphQLSchema(), "v1", 0, Duration.ofSeconds(90)).schemaHash();
        }
        @Override public void close() {
            client.close();
            if (advertiser != null) advertiser.close();
            if (server != null) server.close();
        }
    }
}
