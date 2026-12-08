package io.github.chriswhiteley.graphqlrouter;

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

    @Test void rootDefaultsToAllDescendants() {
        var plan = planner.plan(scope("root", null), "customerSearch", "v1",
                List.of(provider("root.uk"), provider("root.us"), provider("root.us.texas")));
        assertEquals(3, plan.expectedOutcomes());
    }

    @Test void narrowerScopeExcludesAncestorsSiblingsAndSimilarPrefixes() {
        var texas = provider("root.us.texas");
        var plan = planner.plan(scope("root", "root.us"), "customerSearch", "v1",
                List.of(provider("root"), provider("root.uk"), provider("root.usa"), texas));
        assertEquals(List.of(texas), plan.targets());
    }

    @Test void usDefaultsToItsOwnSubtree() {
        var us = provider("root.us");
        var california = provider("root.us.california");
        var plan = planner.plan(scope("root.us", null), "customerSearch", "v1",
                List.of(provider("root"), provider("root.uk"), us, california));
        assertEquals(List.of(us, california), plan.targets());
    }

    @Test void parentAndSiblingScopesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> scope("root.us", "root"));
        assertThrows(IllegalArgumentException.class, () -> scope("root.us", "root.uk"));
        assertThrows(IllegalArgumentException.class, () -> scope("root.us.texas", "root.us"));
    }

    @Test void capabilityAndSchemaMustMatch() {
        var otherField = new Provider("orders", new Domain("root.us"), "v1", Set.of("orders"));
        var incompatible = new Provider("customers", new Domain("root.uk"), "v2", Set.of("customerSearch"));
        assertEquals(0, planner.plan(scope("root", null), "customerSearch", "v1",
                List.of(otherField, incompatible)).expectedOutcomes());
    }

    @Test void duplicateAdvertisementsDoNotAddExpectedOutcomes() {
        var us = provider("root.us");
        assertEquals(1, planner.plan(scope("root", null), "customerSearch", "v1",
                List.of(us, us)).expectedOutcomes());
    }

    @Test void planIsUnaffectedByLaterDiscoveryChanges() {
        var providers = new ArrayList<>(List.of(provider("root.uk")));
        var plan = planner.plan(scope("root", null), "customerSearch", "v1", providers);
        providers.add(provider("root.us"));
        assertEquals(1, plan.expectedOutcomes());
        assertThrows(UnsupportedOperationException.class, () -> plan.targets().clear());
    }

    @Test void emptyAndMalformedDomainsAreRejected() {
        for (String value : List.of("", " ", ".root", "root.", "root..us", "root/us")) {
            assertThrows(IllegalArgumentException.class, () -> new Domain(value));
        }
    }

    @Test void conflictingLogicalRegistrationsAreRejected() {
        var us = provider("root.us");
        var conflicting = new Provider("customers", us.domain(), "v1", Set.of("customerSearch", "other"));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(scope("root", null),
                "customerSearch", "v1", List.of(us, conflicting)));
    }
}
