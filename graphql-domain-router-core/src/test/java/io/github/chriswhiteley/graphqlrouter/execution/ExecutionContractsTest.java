package io.github.chriswhiteley.graphqlrouter.execution;
import graphql.language.OperationDefinition;
import io.github.chriswhiteley.eventrouter.Domain;
import io.github.chriswhiteley.graphqlrouter.*;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ExecutionContractsTest {
    @Test void nestedVariablesAreImmutableAndPreserveExplicitNulls() {
        var nested = new ArrayList<Object>(); nested.add(null); nested.add("original");
        var source = new HashMap<String, Object>(); source.put("nested", nested); source.put("absent", null);
        var request = new GraphQlRequest("{ping}", source, null);
        nested.set(1, "changed"); source.clear();
        assertTrue(request.variables().containsKey("absent")); assertNull(request.variables().get("absent"));
        assertEquals("original", ((List<?>) request.variables().get("nested")).get(1));
        assertThrows(UnsupportedOperationException.class, () -> request.variables().clear());
    }
    @Test void operationSelectionAndRootFragmentsUseRealGraphQlParser() {
        var selected = GraphQlOperation.parse(new GraphQlRequest(
                "query A { first } query B { alias:second ...F } fragment F on Query { third }", Map.of(), "B"));
        assertEquals(OperationDefinition.Operation.QUERY, selected.type()); assertEquals(Set.of("second", "third"), selected.rootFields());
        assertThrows(IllegalArgumentException.class, () -> GraphQlOperation.parse(new GraphQlRequest("query A {a} query B {b}", Map.of(), null)));
        assertThrows(IllegalArgumentException.class, () -> GraphQlOperation.parse(new GraphQlRequest("{...F} fragment F on Query {...F}", Map.of(), null)));
    }
    @Test void completeOperationRequiresAllRootFieldsAtEachRecipient() {
        var both = new Provider("both", new Domain("commerce.uk"), "v1", Set.of("first", "second"));
        var one = new Provider("one", new Domain("commerce.us"), "v1", Set.of("first"));
        var plan = new QueryRoutingPlanner().plan(QueryScope.resolve(new Domain("commerce"), Optional.empty()),
                Set.of("first", "second"), "v1", List.of(both, one));
        assertEquals(List.of(both), plan.targets());
    }
    @Test void requestAndTimeoutBoundsAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new GraphQlRequest(" ", Map.of(), null));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionOptions(Optional.empty(), Duration.ZERO, "v1"));
        assertThrows(IllegalArgumentException.class, () -> new ExecutionOptions(Optional.empty(), Duration.ofHours(1), "v1"));
        assertThrows(IllegalArgumentException.class, () -> new GraphQlRequest("{ping}", Map.of("value", Double.NaN), null));
        assertThrows(IllegalArgumentException.class, () -> new GraphQlRequest("{ping}", Map.of("value", new java.util.concurrent.atomic.AtomicInteger()), null));
    }
}
