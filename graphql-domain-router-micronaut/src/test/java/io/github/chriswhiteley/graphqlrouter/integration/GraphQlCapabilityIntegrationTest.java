package io.github.chriswhiteley.graphqlrouter.integration;

import io.github.chriswhiteley.eventrouter.Domain;
import io.github.chriswhiteley.graphqlrouter.QueryScope;
import io.github.chriswhiteley.graphqlrouter.example.CapabilityDiscoveryExample;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class GraphQlCapabilityIntegrationTest {
    @Test void annotatedHandlersDiscoverUkAndUsThroughSerializedEvents() {
        assertDoesNotThrow(() -> CapabilityDiscoveryExample.main(new String[0]));
    }
    @Test void missedEarlyAdvertisementIsRecoveredByLaterDiscoveryRequest() {
        try (var network = new CapabilityDiscoveryExample.Network()) {
            var uk = network.provider("customers-uk", "commerce.uk");
            uk.components.advertiser().orElseThrow().advertiseNow(); // No client exists yet.
            var client = network.client("client", "commerce");
            network.connectKnownHandlers();
            assertTrue(client.components.registry().snapshot().isEmpty());
            client.components.discovery().requestNow();
            assertEquals("customers-uk", client.components.registry().queryProviders().getFirst().serviceId());
        }
    }
    @Test void routerStartupAndShutdownDriveComponentLifecycle() throws Exception {
        try (var network = new CapabilityDiscoveryExample.Network()) {
            var client = network.client("client", "commerce");
            var uk = network.provider("uk", "commerce.uk");
            network.connectKnownHandlers();
            client.start();
            uk.start();
            client.firstAdvertisement.get(2, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(1, client.components.registry().snapshot().size());
            uk.stop();
            assertThrows(IllegalStateException.class, () -> uk.components.advertiser().orElseThrow().start());
        }
    }
    @Test void siblingScopeCannotDiscoverProvidersAndQueryCannotWiden() {
        try (var network = new CapabilityDiscoveryExample.Network()) {
            var client = network.client("us-client", "commerce.us");
            network.provider("customers-uk", "commerce.uk");
            network.provider("customers-us", "commerce.us");
            network.connectKnownHandlers();
            client.components.discovery().requestNow();
            assertEquals(1, client.components.registry().snapshot().size());
            assertThrows(IllegalArgumentException.class, () -> QueryScope.resolve(client.domain,
                    Optional.of(new Domain("commerce"))));
        }
    }
}
