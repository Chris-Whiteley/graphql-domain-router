package io.github.chriswhiteley.graphqlrouter;

import io.github.chriswhiteley.eventrouter.Domain;

import java.util.Objects;
import java.util.Optional;

/** Validates narrowing against the service's configured domain, not client input. */
public record QueryScope(Domain callerDomain, Domain effectiveDomain) {
    public QueryScope {
        Objects.requireNonNull(callerDomain, "callerDomain");
        Objects.requireNonNull(effectiveDomain, "effectiveDomain");
        if (!callerDomain.contains(effectiveDomain)) {
            throw new IllegalArgumentException("Requested domain is outside caller subtree");
        }
    }

    public static QueryScope resolve(Domain configuredCaller, Optional<Domain> requested) {
        Objects.requireNonNull(configuredCaller, "configuredCaller");
        Objects.requireNonNull(requested, "requested");
        return new QueryScope(configuredCaller, requested.orElse(configuredCaller));
    }

    public boolean includes(Domain providerDomain) {
        return effectiveDomain.contains(providerDomain);
    }
}
