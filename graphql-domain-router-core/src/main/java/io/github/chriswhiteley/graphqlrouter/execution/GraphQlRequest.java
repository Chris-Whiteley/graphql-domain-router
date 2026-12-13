package io.github.chriswhiteley.graphqlrouter.execution;
import java.util.Map;
import java.util.Objects;
public record GraphQlRequest(String document, Map<String, Object> variables, String operationName) {
    public GraphQlRequest {
        if (Objects.requireNonNull(document, "document").isBlank() || document.length() > 1_000_000)
            throw new IllegalArgumentException("GraphQL document is empty or too large");
        variables = JsonValues.map(variables);
        if (operationName != null && operationName.isBlank()) operationName = null;
    }
}
