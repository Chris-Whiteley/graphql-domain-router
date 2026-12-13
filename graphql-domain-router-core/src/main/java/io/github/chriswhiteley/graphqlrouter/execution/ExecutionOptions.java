package io.github.chriswhiteley.graphqlrouter.execution;
import io.github.chriswhiteley.eventrouter.Domain;
import java.time.Duration;
import java.util.Optional;
import java.util.Objects;
public record ExecutionOptions(Optional<Domain> domain, Duration timeout, String schemaVersion) {
    public ExecutionOptions {
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.toMillis() < 1 || timeout.compareTo(Duration.ofMinutes(5)) > 0)
            throw new IllegalArgumentException("Timeout must be between one millisecond and five minutes");
        if (Objects.requireNonNull(schemaVersion, "schemaVersion").isBlank())
            throw new IllegalArgumentException("schemaVersion is required");
    }
    public static ExecutionOptions defaults() {
        return new ExecutionOptions(Optional.empty(), Duration.ofSeconds(3), "v1");
    }
}
