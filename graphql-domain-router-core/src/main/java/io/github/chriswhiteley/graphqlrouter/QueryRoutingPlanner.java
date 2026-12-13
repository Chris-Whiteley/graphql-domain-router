package io.github.chriswhiteley.graphqlrouter;

import io.github.chriswhiteley.eventrouter.Domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** Plans one validated root field against providers of the approved schema version. */
public final class QueryRoutingPlanner {
    public QueryRoutingPlan plan(QueryScope scope, String queryField, String schemaVersion,
                                 Collection<Provider> providers) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(queryField, "queryField");
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        if (!queryField.matches("[_A-Za-z][_0-9A-Za-z]*") || schemaVersion.isBlank()) {
            throw new IllegalArgumentException("A root field and schema version are required");
        }
        var targets = providers.stream()
                .filter(provider -> scope.includes(provider.domain()))
                .filter(provider -> provider.schemaVersion().equals(schemaVersion))
                .filter(provider -> provider.queryFields().contains(queryField))
                .distinct()
                .sorted(Comparator.comparing((Provider provider) -> provider.domain().value())
                        .thenComparing(Provider::serviceId))
                .toList();
        // Conflicting discovery metadata must be reconciled before planning.
        Set<TargetKey> identities = new HashSet<>();
        for (var provider : targets) {
            if (!identities.add(new TargetKey(provider.serviceId(), provider.domain()))) {
                throw new IllegalArgumentException("Conflicting logical provider registrations");
            }
        }
        return new QueryRoutingPlan(scope, targets);
    }

    private record TargetKey(String serviceId, Domain domain) {}
}
