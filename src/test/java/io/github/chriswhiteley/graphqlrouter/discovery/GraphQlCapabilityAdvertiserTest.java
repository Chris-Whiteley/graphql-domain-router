package io.github.chriswhiteley.graphqlrouter.discovery;

import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.GlobalHandler;
import io.github.chriswhiteley.graphqlrouter.contracts.*;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class GraphQlCapabilityAdvertiserTest {
    final List<RemoteServiceEvent> sent = new CopyOnWriteArrayList<>();
    final DiscoveryTestSupport.MutableClock clock = new DiscoveryTestSupport.MutableClock();
    final AtomicReference<graphql.schema.GraphQLSchema> schema = new AtomicReference<>(DiscoveryTestSupport.customers());
    final EventDispatcher dispatcher;
    GraphQlCapabilityAdvertiserTest() {
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); });
        for (var name : List.of(GraphQlEvents.CAPABILITIES_ADVERTISED, GraphQlEvents.CAPABILITIES_REQUESTED)) {
            handlers.add(name, GlobalHandler.builder().fromServiceId("uk").fromDomain("commerce.uk")
                    .toServiceId("client").remoteServicesDomain("commerce").publisher(sent::add).build());
        }
        dispatcher = new EventDispatcher(handlers);
    }
    GraphQlCapabilityAdvertiser advertiser() {
        return new GraphQlCapabilityAdvertiser(new Domain("commerce.uk"), schema::get, () -> "v1",
                new GraphQlSchemaInspector(), dispatcher, clock, Duration.ofSeconds(30), Duration.ofSeconds(90));
    }
    @Test void envelopeOwnsIdentityAndRefreshReinspectsChangedSchema() {
        try (var advertiser = advertiser()) {
            advertiser.advertiseNow();
            schema.set(DiscoveryTestSupport.schema("type Query { ping: String }"));
            advertiser.advertiseNow();
            var firstEvent = (GlobalEvent<?>) sent.getFirst().getEvent();
            var lastEvent = (GlobalEvent<?>) sent.getLast().getEvent();
            var first = (GraphQlCapabilities) firstEvent.getSource();
            var last = (GraphQlCapabilities) lastEvent.getSource();
            assertEquals("uk", lastEvent.getFromServiceId());
            assertEquals("commerce.uk", lastEvent.getFromDomain());
            assertTrue(last.advertisedAtEpochMillis() > first.advertisedAtEpochMillis());
            assertNotEquals(first.schemaHash(), last.schemaHash());
            assertEquals(java.util.Set.of("ping"), last.queries());
            assertTrue(java.util.Arrays.stream(GraphQlCapabilities.class.getRecordComponents())
                    .noneMatch(component -> component.getName().equals("serviceId") || component.getName().equals("domain")));
        }
    }
    @Test void requestsFromSameBranchTriggerAdvertisementButSiblingsAndLegacySendersDoNot() {
        try (var advertiser = advertiser()) {
            advertiser.onCapabilitiesRequested(GlobalEvent.globalBuilder().name(GraphQlEvents.CAPABILITIES_REQUESTED)
                    .fromServiceId("us").fromDomain("commerce.us").build());
            advertiser.onCapabilitiesRequested(GlobalEvent.globalBuilder().name(GraphQlEvents.CAPABILITIES_REQUESTED)
                    .fromServiceId("old").build());
            assertTrue(sent.isEmpty());
            advertiser.onCapabilitiesRequested(GlobalEvent.globalBuilder().name(GraphQlEvents.CAPABILITIES_REQUESTED)
                    .fromServiceId("client").fromDomain("commerce").build());
            assertEquals(1, sent.size());
        }
    }
    @Test void discoveryRequestUsesRouterEnvelopeWithoutPayloadIdentity() {
        try (var discovery = new GraphQlCapabilityDiscovery(dispatcher, Duration.ofSeconds(30))) {
            discovery.requestNow();
            var event = (GlobalEvent<?>) sent.getFirst().getEvent();
            assertEquals(GraphQlEvents.CAPABILITIES_REQUESTED, event.getName());
            assertEquals("uk", event.getFromServiceId());
            assertNull(event.getSource());
        }
    }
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
