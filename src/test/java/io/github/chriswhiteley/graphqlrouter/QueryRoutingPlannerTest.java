package io.github.chriswhiteley.graphqlrouter;

import io.github.chriswhiteley.eventrouter.Domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class QueryRoutingPlannerTest {
    private final QueryRoutingPlanner planner = new QueryRoutingPlanner();

    private Provider provider(String domain) {
        return new Provider("customers", new Domain(domain), "v1", Set.of("customerSearch"));
    }

    private QueryScope scope(String caller, String requested) {
        return QueryScope.resolve(new Domain(caller), Optional.ofNullable(requested).map(Domain::new));
    }

    @Test void commerceDefaultsToAllDescendants() {
        var plan = planner.plan(scope("commerce", null), "customerSearch", "v1",
                List.of(provider("commerce.uk"), provider("commerce.us"), provider("commerce.us.texas")));
        assertEquals(3, plan.expectedOutcomes());
    }

    @Test void narrowerScopeExcludesAncestorsSiblingsAndSimilarPrefixes() {
        var texas = provider("commerce.us.texas");
        var plan = planner.plan(scope("commerce", "commerce.us"), "customerSearch", "v1",
                List.of(provider("commerce"), provider("commerce.uk"), provider("commerce.usa"), texas));
        assertEquals(List.of(texas), plan.targets());
    }

    @Test void usDefaultsToItsOwnSubtree() {
        var us = provider("commerce.us");
        var california = provider("commerce.us.california");
        var plan = planner.plan(scope("commerce.us", null), "customerSearch", "v1",
                List.of(provider("commerce"), provider("commerce.uk"), us, california));
        assertEquals(List.of(us, california), plan.targets());
    }

    @Test void parentAndSiblingScopesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> scope("commerce.us", "commerce"));
        assertThrows(IllegalArgumentException.class, () -> scope("commerce.us", "commerce.uk"));
        assertThrows(IllegalArgumentException.class, () -> scope("commerce.us.texas", "commerce.us"));
    }

    @Test void capabilityAndSchemaMustMatch() {
        var otherField = new Provider("orders", new Domain("commerce.us"), "v1", Set.of("orders"));
        var incompatible = new Provider("customers", new Domain("commerce.uk"), "v2", Set.of("customerSearch"));
        assertEquals(0, planner.plan(scope("commerce", null), "customerSearch", "v1",
                List.of(otherField, incompatible)).expectedOutcomes());
    }

    @Test void duplicateAdvertisementsDoNotAddExpectedOutcomes() {
        var us = provider("commerce.us");
        assertEquals(1, planner.plan(scope("commerce", null), "customerSearch", "v1",
                List.of(us, us)).expectedOutcomes());
    }

    @Test void planIsUnaffectedByLaterDiscoveryChanges() {
        var providers = new ArrayList<>(List.of(provider("commerce.uk")));
        var plan = planner.plan(scope("commerce", null), "customerSearch", "v1", providers);
        providers.add(provider("commerce.us"));
        assertEquals(1, plan.expectedOutcomes());
        assertThrows(UnsupportedOperationException.class, () -> plan.targets().clear());
    }

    @Test void emptyAndMalformedDomainsAreRejected() {
        for (String value : List.of("", " ", ".commerce", "commerce.", "commerce..us", "commerce/us")) {
            assertThrows(IllegalArgumentException.class, () -> new Domain(value));
        }
    }

    @Test void conflictingLogicalRegistrationsAreRejected() {
        var us = provider("commerce.us");
        var conflicting = new Provider("customers", us.domain(), "v1", Set.of("customerSearch", "other"));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(scope("commerce", null),
                "customerSearch", "v1", List.of(us, conflicting)));
    }
}
