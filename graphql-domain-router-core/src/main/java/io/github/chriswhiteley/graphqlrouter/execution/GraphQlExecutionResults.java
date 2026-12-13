package io.github.chriswhiteley.graphqlrouter.execution;
import java.util.List;
/** One independently attributed outcome per intended provider. failureCode is NO_PROVIDER for an empty plan. */
public record GraphQlExecutionResults(String requestId, List<ProviderExecutionResult> results, String failureCode) {
    public GraphQlExecutionResults { results = List.copyOf(results); }
}
