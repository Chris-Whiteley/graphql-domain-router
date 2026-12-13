package io.github.chriswhiteley.graphqlrouter.execution;
import java.util.Map;
public record ProviderExecutionResult(String serviceId, String domain, ExecutionStatus status,
                                      Map<String, Object> response, String failureCode, String failureMessage) {
    public ProviderExecutionResult { response = response == null ? null : JsonValues.map(response); }
}
