package io.github.chriswhiteley.graphqlrouter;

import java.util.List;
import java.util.Objects;

/** Immutable intended recipients; this does not guarantee replies or publish messages. */
public record QueryRoutingPlan(QueryScope scope, List<Provider> targets) {
    public QueryRoutingPlan {
        Objects.requireNonNull(scope, "scope");
        targets = List.copyOf(targets);
        if (targets.stream().anyMatch(provider -> !scope.includes(provider.domain()))) {
            throw new IllegalArgumentException("Target outside query scope");
        }
    }

    public int expectedOutcomes() {
        return targets.size();
    }
}
