package io.github.chriswhiteley.graphqlrouter.discovery;

import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.graphqlrouter.QueryScope;
import io.github.chriswhiteley.graphqlrouter.contracts.*;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class GraphQlCapabilityRegistryTest {
    final DiscoveryTestSupport.MutableClock clock = new DiscoveryTestSupport.MutableClock();
    final GraphQlSchemaInspector inspector = new GraphQlSchemaInspector();
    final GraphQlCapabilityRegistry registry = new GraphQlCapabilityRegistry(new Domain("commerce"),
            clock, inspector, capability -> capability.schemaVersion().equals("v1"));

    GraphQlCapabilities capabilities(long timestamp) {
        return inspector.inspect(DiscoveryTestSupport.customers(), "v1", timestamp, Duration.ofSeconds(90));
    }
    GlobalEvent<GraphQlCapabilities> incoming(String service, String domain, GraphQlCapabilities payload) {
        return GlobalEvent.<GraphQlCapabilities>globalBuilder().name(GraphQlEvents.CAPABILITIES_ADVERTISED)
                .fromServiceId(service).fromDomain(domain).source(payload).build();
    }

    @Test void realWirePayloadPopulatesRegistryAndPlannerUsingEnvelopeIdentity() throws Exception {
        var uk = incoming("uk", "commerce.uk", capabilities(1));
        var decoded = (GlobalEvent<GraphQlCapabilities>) NamedEvent.decode(uk.encode());
        registry.onCapabilities(decoded);
        registry.onCapabilities(incoming("us", "commerce.us", capabilities(1)));
        var plan = registry.plan(QueryScope.resolve(new Domain("commerce"), Optional.empty()), "customerSearch", "v1");
        assertEquals(2, plan.expectedOutcomes());
        var us = registry.plan(QueryScope.resolve(new Domain("commerce"), Optional.of(new Domain("commerce.us"))),
                "customerSearch", "v1");
        assertEquals("us", us.targets().getFirst().serviceId());
        assertEquals(Set.of("updateCustomer"), registry.capabilities("uk", new Domain("commerce.uk")).orElseThrow().mutations());
    }
    @Test void fullReplacementRemovesFieldsAndUnsupportedVersionRemovesEligibilityImmediately() {
        registry.onCapabilities(incoming("uk", "commerce.uk", capabilities(1)));
        var changed = inspector.inspect(DiscoveryTestSupport.schema("type Query { ping: String }"),
                "v1", 2, Duration.ofSeconds(90));
        registry.onCapabilities(incoming("uk", "commerce.uk", changed));
        assertEquals(Set.of("ping"), registry.queryProviders().getFirst().queryFields());
        var incompatible = inspector.inspect(DiscoveryTestSupport.customers(), "v2", 3, Duration.ofSeconds(90));
        registry.onCapabilities(incoming("uk", "commerce.uk", incompatible));
        assertTrue(registry.snapshot().isEmpty());
    }
    @Test void outOfOrderAndDuplicateAdvertisementsDoNotRenewLeaseOrRestoreOldFields() {
        registry.onCapabilities(incoming("uk", "commerce.uk", capabilities(2)));
        clock.now += 80_000;
        registry.onCapabilities(incoming("uk", "commerce.uk", capabilities(1)));
        registry.onCapabilities(incoming("uk", "commerce.uk", capabilities(2)));
        clock.now += 10_001;
        assertTrue(registry.snapshot().isEmpty());
        registry.onCapabilities(incoming("uk", "commerce.uk", capabilities(2)));
        assertTrue(registry.snapshot().isEmpty());
        registry.onCapabilities(incoming("uk", "commerce.uk", capabilities(3)));
        assertEquals(1, registry.snapshot().size());
    }
    @Test void siblingsAreIgnoredLegacySenderDomainIsRejectedAndScopeCannotBeForged() {
        var usRegistry = new GraphQlCapabilityRegistry(new Domain("commerce.us"), clock, inspector, ignored -> true);
        usRegistry.onCapabilities(incoming("uk", "commerce.uk", capabilities(1)));
        assertTrue(usRegistry.snapshot().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> registry.onCapabilities(incoming("old", null, capabilities(1))));
        assertThrows(IllegalArgumentException.class, () -> usRegistry.plan(
                QueryScope.resolve(new Domain("commerce"), Optional.empty()), "customer", "v1"));
    }
    @Test void sameVersionDifferentHashCanBeRejectedByCompatibilityPolicy() {
        var expected = capabilities(1).schemaHash();
        var strict = new GraphQlCapabilityRegistry(new Domain("commerce"), clock, inspector,
                capability -> capability.schemaVersion().equals("v1") && capability.schemaHash().equals(expected));
        var changed = inspector.inspect(DiscoveryTestSupport.schema("type Query { ping: String }"),
                "v1", 2, Duration.ofSeconds(90));
        strict.onCapabilities(incoming("uk", "commerce.uk", changed));
        assertTrue(strict.snapshot().isEmpty());
    }
}
