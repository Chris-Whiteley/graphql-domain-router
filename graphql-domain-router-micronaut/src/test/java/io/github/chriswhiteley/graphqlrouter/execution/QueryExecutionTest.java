package io.github.chriswhiteley.graphqlrouter.execution;

import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class QueryExecutionTest {
    ExecutionOptions options(long millis, String domain) {
        return new ExecutionOptions(Optional.ofNullable(domain).map(Domain::new), Duration.ofMillis(millis), "v1");
    }
    GraphQlExecutionResults execute(ExecutionTestNetwork network, String document, Map<String, Object> variables, ExecutionOptions options) throws Exception {
        return network.gateway.client.execute(new GraphQlRequest(document, variables, null), options).get(3, TimeUnit.SECONDS);
    }
    @Test void queryExecutesAtTwoProvidersWithVariablesAndDomainProvenance() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.provider("us", "commerce.us"); network.connectAndAdvertise();
            var result = execute(network, "query($who:String!){ greeting(who:$who) }", Map.of("who", "Chris"), options(2000, null));
            assertEquals(2, result.results().size());
            assertEquals(Set.of("commerce.uk", "commerce.us"), result.results().stream().map(ProviderExecutionResult::domain).collect(java.util.stream.Collectors.toSet()));
            for (var provider : result.results()) {
                assertEquals(ExecutionStatus.COMPLETED, provider.status());
                assertEquals(provider.serviceId() + ":Chris", ((Map<?, ?>) provider.response().get("data")).get("greeting"));
            }
            assertEquals(0, network.gateway.client.pendingRequestCount());
        }
    }
    @Test void aliasesFragmentsExplicitNullAndOperationSelectionWork() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            var variables = new HashMap<String, Object>(); variables.put("value", null);
            var request = new GraphQlRequest("query Other { greeting(who:\"other\") } query Selected($value:String){ hi:greeting(who:\"Chris\") ...Fields } fragment Fields on Query { optional(value:$value) }", variables, "Selected");
            var result = network.gateway.client.execute(request, options(2000, null)).get(3, TimeUnit.SECONDS);
            var data = (Map<?, ?>) result.results().getFirst().response().get("data");
            assertEquals("uk:Chris", data.get("hi")); assertTrue(data.containsKey("optional")); assertNull(data.get("optional"));
        }
    }
    @Test void narrowingSelectsOneProviderAndCannotWidenOrSelectSibling() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.provider("us", "commerce.us"); network.connectAndAdvertise();
            var result = execute(network, "{greeting(who:\"Chris\")}", Map.of(), options(2000, "commerce.us"));
            assertEquals(1, result.results().size()); assertEquals("us", result.results().getFirst().serviceId());
            assertThrows(CompletionException.class, () -> network.gateway.client.execute(
                    new GraphQlRequest("{greeting(who:\"Chris\")}", Map.of(), null), options(100, "network")).join());
        }
    }
    @Test void invalidArgumentsAndVariablesReturnStandardGraphQlErrorsWithoutData() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            for (var query : List.of("{ greeting(unknown:1) }", "query($who:String!){greeting(who:$who)}")) {
                var result = execute(network, query, Map.of(), options(2000, null));
                var response = result.results().getFirst().response();
                assertEquals(ExecutionStatus.COMPLETED, result.results().getFirst().status());
                assertTrue(response.containsKey("errors")); assertFalse(response.containsKey("data"));
            }
        }
    }
    @Test void resolverErrorsPreserveNullDataAndErrorPaths() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            var response = execute(network, "{fail}", Map.of(), options(2000, null)).results().getFirst().response();
            assertTrue(response.containsKey("data")); assertNull(response.get("data"));
            assertEquals(List.of("fail"), ((Map<?, ?>)((List<?>) response.get("errors")).getFirst()).get("path"));
        }
    }
    @Test void partialSuccessSurvivesTimeoutAndLateOrDuplicateRepliesAreIgnored() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            var uk = network.provider("uk", "commerce.uk"); var us = network.provider("us", "commerce.us");
            network.duplicateReplies = true; network.connectAndAdvertise(); uk.slow.complete("quick");
            var result = execute(network, "{slow}", Map.of(), options(300, null));
            assertEquals(ExecutionStatus.COMPLETED, result.results().stream().filter(r -> r.serviceId().equals("uk")).findFirst().orElseThrow().status());
            assertEquals(ExecutionStatus.TIMEOUT, result.results().stream().filter(r -> r.serviceId().equals("us")).findFirst().orElseThrow().status());
            us.slow.complete("late");
            assertEquals(0, network.gateway.client.pendingRequestCount());
            assertEquals(ExecutionStatus.TIMEOUT, result.results().stream().filter(r -> r.serviceId().equals("us")).findFirst().orElseThrow().status());
        }
    }
    @Test void unplannedSendersCannotCompleteRequestsAndManifestDoesNotGrow() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            network.dropReply = ignored -> true;
            var future = network.gateway.client.execute(new GraphQlRequest("{greeting(who:\"Chris\")}", Map.of(), null), options(300, null));
            var id = network.requests.getFirst().requestId();
            var reply = new ExecutionReply(id, ExecutionStatus.COMPLETED, Map.of("data", Map.of("greeting", "forged")), null, null);
            network.gateway.client.onReply(GlobalEvent.<ExecutionReply>globalBuilder().name(GraphQlEvents.EXECUTION_REPLIED)
                    .fromServiceId("stranger").fromDomain("commerce.uk").source(reply).build());
            network.gateway.client.onReply(GlobalEvent.<ExecutionReply>globalBuilder().name(GraphQlEvents.EXECUTION_REPLIED)
                    .fromServiceId("uk").fromDomain("commerce.us").source(reply).build());
            var late = network.provider("late", "commerce.us"); network.connectAndAdvertise();
            var result = future.get(2, TimeUnit.SECONDS);
            assertEquals(1, result.results().size()); assertEquals("uk", result.results().getFirst().serviceId());
            assertEquals(ExecutionStatus.TIMEOUT, result.results().getFirst().status());
        }
    }
    @Test void noProviderMissingRouteAndMalformedRequestsCompleteExplicitly() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            assertEquals("NO_PROVIDER", execute(network, "{greeting(who:\"Chris\")}", Map.of(), options(100, null)).failureCode());
            network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            for (var handler : List.copyOf(network.gateway.handlers.get(GraphQlEvents.EXECUTION_REQUESTED)))
                network.gateway.handlers.remove(GraphQlEvents.EXECUTION_REQUESTED, handler);
            assertEquals(ExecutionStatus.UNAVAILABLE, execute(network, "{greeting(who:\"Chris\")}", Map.of(), options(100, null)).results().getFirst().status());
            assertThrows(CompletionException.class, () -> network.gateway.client.execute(
                    new GraphQlRequest("{", Map.of(), null), options(100, null)).join());
            assertEquals(0, network.gateway.client.pendingRequestCount());
        }
    }
    @Test void mutationIsRejectedAtClientAndCannotBypassServerThroughMessaging() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            var uk = network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            var operation = new GraphQlRequest("mutation {touch}", Map.of(), null);
            assertThrows(CompletionException.class, () -> network.gateway.client.execute(operation, options(1000, null)).join());
            assertTrue(network.requests.isEmpty());
            network.gateway.dispatcher.dispatchEvent(new Event<>(GraphQlEvents.EXECUTION_REQUESTED,
                    new ExecutionRequest("raw-write", operation, uk.schemaHash(), System.currentTimeMillis()+2000), "uk"));
            var reply = network.replies.poll(2, TimeUnit.SECONDS);
            assertNotNull(reply); assertEquals("UNSUPPORTED_OPERATION", reply.failureCode()); assertEquals(0, uk.mutationCalls.get());
        }
    }
    @Test void serverRejectsStaleSchemaAndExpiredRequests() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            var uk = network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            var operation = new GraphQlRequest("{greeting(who:\"Chris\")}", Map.of(), null);
            for (var request : List.of(new ExecutionRequest("stale", operation, "0".repeat(64), System.currentTimeMillis()+2000),
                    new ExecutionRequest("expired", operation, uk.schemaHash(), 1))) {
                network.gateway.dispatcher.dispatchEvent(new Event<>(GraphQlEvents.EXECUTION_REQUESTED, request, "uk"));
                var reply = network.replies.poll(2, TimeUnit.SECONDS); assertNotNull(reply);
                assertEquals(request.requestId().equals("stale") ? "SCHEMA_CHANGED" : "DEADLINE_EXPIRED", reply.failureCode());
            }
        }
    }
    @Test void cancellingAndClosingClientsCleanUpPendingRequests() throws Exception {
        try (var network = new ExecutionTestNetwork()) {
            network.provider("uk", "commerce.uk"); network.connectAndAdvertise();
            var request = new GraphQlRequest("{slow}", Map.of(), null);
            var cancelled = network.gateway.client.execute(request, options(2000, null)); cancelled.cancel(true);
            assertEquals(0, network.gateway.client.pendingRequestCount());
            var closed = network.gateway.client.execute(request, options(2000, null)); network.gateway.client.close();
            assertEquals(ExecutionStatus.CLIENT_CLOSED, closed.get(1, TimeUnit.SECONDS).results().getFirst().status());
            assertEquals(0, network.gateway.client.pendingRequestCount());
        }
    }
}
