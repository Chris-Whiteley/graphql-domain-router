package io.github.chriswhiteley.graphqlrouter.execution;
import java.util.Objects;
/** Sender/reply recipient identity is obtained from the Event Router envelope. */
public record ExecutionRequest(String requestId, GraphQlRequest operation, String schemaHash, long deadlineEpochMillis) {
    public ExecutionRequest {
        if (Objects.requireNonNull(requestId).isBlank()) throw new IllegalArgumentException("requestId required");
        Objects.requireNonNull(operation);
        if (!Objects.requireNonNull(schemaHash).matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid schema hash");
    }
}
