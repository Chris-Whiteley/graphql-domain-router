package io.github.chriswhiteley.graphqlrouter.contracts;

import java.util.Objects;
import java.util.Set;

/** Complete capability snapshot. Sender identity belongs exclusively to the event envelope. */
public record GraphQlCapabilities(String schemaVersion, String schemaHash, String schemaSdl,
                                  Set<String> queries, Set<String> mutations,
                                  long advertisedAtEpochMillis, long leaseMillis) {
    public static final long MAX_LEASE_MILLIS = 300_000;
    public static final int MAX_SCHEMA_LENGTH = 1_000_000;

    public GraphQlCapabilities {
        if (Objects.requireNonNull(schemaVersion, "schemaVersion").isBlank()) {
            throw new IllegalArgumentException("schemaVersion must not be blank");
        }
        if (!Objects.requireNonNull(schemaHash, "schemaHash").matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Expected a SHA-256 schema hash");
        }
        if (Objects.requireNonNull(schemaSdl, "schemaSdl").isBlank()
                || schemaSdl.length() > MAX_SCHEMA_LENGTH) {
            throw new IllegalArgumentException("Schema SDL is empty or exceeds size limit");
        }
        queries = Set.copyOf(queries);
        mutations = Set.copyOf(mutations);
        for (var names : java.util.List.of(queries, mutations)) {
            if (names.stream().anyMatch(name -> !name.matches("[_A-Za-z][_0-9A-Za-z]*") || name.startsWith("__"))) {
                throw new IllegalArgumentException("Invalid advertised GraphQL entry point");
            }
        }
        if (advertisedAtEpochMillis < 0 || leaseMillis <= 0 || leaseMillis > MAX_LEASE_MILLIS) {
            throw new IllegalArgumentException("Invalid advertisement timestamp or lease");
        }
    }
}
