package io.github.chriswhiteley.graphqlrouter.execution;
import java.util.Map;
import java.util.Objects;
/** A COMPLETED response may contain standard GraphQL validation or execution errors. */
public record ExecutionReply(String requestId, ExecutionStatus status, Map<String, Object> response,
                             String failureCode, String failureMessage) {
    public ExecutionReply {
        if (Objects.requireNonNull(requestId).isBlank()) throw new IllegalArgumentException("requestId required");
        Objects.requireNonNull(status);
        response = response == null ? null : JsonValues.map(response);
        if (status == ExecutionStatus.COMPLETED && response == null)
            throw new IllegalArgumentException("Completed GraphQL response is required");
    }
}
