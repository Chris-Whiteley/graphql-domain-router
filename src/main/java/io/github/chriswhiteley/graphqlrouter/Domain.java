package io.github.chriswhiteley.graphqlrouter;

import java.util.Objects;

/** A case-sensitive, dot-separated routing domain. Root is a named segment. */
public record Domain(String value) {
    public Domain {
        Objects.requireNonNull(value, "domain");
        if (!value.matches("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)*")) {
            throw new IllegalArgumentException("Invalid domain: " + value);
        }
    }

    public boolean contains(Domain candidate) {
        Objects.requireNonNull(candidate, "candidate");
        return candidate.equals(this) || candidate.value.startsWith(value + ".");
    }
}
