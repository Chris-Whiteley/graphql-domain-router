package io.github.chriswhiteley.graphqlrouter.server;

import io.github.chriswhiteley.graphqlrouter.testsupport.DiscoveryTestSupport;

import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.GlobalHandler;
import io.github.chriswhiteley.graphqlrouter.contracts.*;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
        return new GraphQlCapabilityAdvertiser(schema::get, () -> "v1",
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
    @Test void deliveredRequestTriggersAdvertisementWithoutRecheckingSenderMetadata() {
        try (var advertiser = advertiser()) {
            // Delivery eligibility belongs to Event Router. This handler needs no sender metadata.
            advertiser.onCapabilitiesRequested(GlobalEvent.globalBuilder().name(GraphQlEvents.CAPABILITIES_REQUESTED)
                    .fromServiceId("legacy-client").build());
            assertEquals(1, sent.size());
        }
    }

}
