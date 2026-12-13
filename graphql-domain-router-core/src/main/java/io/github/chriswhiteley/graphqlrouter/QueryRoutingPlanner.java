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
        return plan(scope, Set.of(Objects.requireNonNull(queryField)), schemaVersion, providers);
    }

    /** A complete operation must be executable independently by each selected provider. */
    public QueryRoutingPlan plan(QueryScope scope, Set<String> queryFields, String schemaVersion,
                                 Collection<Provider> providers) {
        Objects.requireNonNull(scope, "scope");
        queryFields = Set.copyOf(queryFields);
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        if (queryFields.isEmpty() || queryFields.stream().anyMatch(field -> !field.matches("[_A-Za-z][_0-9A-Za-z]*"))
                || schemaVersion.isBlank()) {
            throw new IllegalArgumentException("Root fields and schema version are required");
        }
        var requiredFields = queryFields;
        var targets = providers.stream()
                .filter(provider -> scope.includes(provider.domain()))
                .filter(provider -> provider.schemaVersion().equals(schemaVersion))
                .filter(provider -> provider.queryFields().containsAll(requiredFields))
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
