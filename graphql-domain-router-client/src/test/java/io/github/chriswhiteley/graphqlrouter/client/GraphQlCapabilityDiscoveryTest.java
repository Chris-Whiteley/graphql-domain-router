package io.github.chriswhiteley.graphqlrouter.client;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.eventrouter.global.GlobalHandler;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;
class GraphQlCapabilityDiscoveryTest {
    final ArrayList<RemoteServiceEvent> sent = new ArrayList<>();
    final EventDispatcher dispatcher;
    GraphQlCapabilityDiscoveryTest() {
        var handlers = new EventHandlers(endpoint -> { throw new AssertionError(); });
        handlers.add(GraphQlEvents.CAPABILITIES_REQUESTED, GlobalHandler.builder()
                .fromServiceId("uk").fromDomain("commerce.uk").toServiceId("client")
                .remoteServicesDomain("commerce").publisher(sent::add).build());
        dispatcher = new EventDispatcher(handlers);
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
}
