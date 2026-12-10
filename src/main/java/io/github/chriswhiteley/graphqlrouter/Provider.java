package io.github.chriswhiteley.graphqlrouter;

import io.github.chriswhiteley.eventrouter.Domain;

import java.util.Objects;
import java.util.Set;

/** Logical provider metadata after discovery validation; replica selection is separate. */
public record Provider(String serviceId, Domain domain, String schemaVersion, Set<String> queryFields) {
    public Provider {
        if (Objects.requireNonNull(serviceId, "serviceId").isBlank()) {
            throw new IllegalArgumentException("serviceId must not be blank");
        }
        Objects.requireNonNull(domain, "domain");
        if (Objects.requireNonNull(schemaVersion, "schemaVersion").isBlank()) {
            throw new IllegalArgumentException("schemaVersion must not be blank");
        }
        queryFields = Set.copyOf(queryFields);
        if (queryFields.stream().anyMatch(field -> !field.matches("[_A-Za-z][_0-9A-Za-z]*"))) {
            throw new IllegalArgumentException("Invalid GraphQL root field name");
        }
    }
}
