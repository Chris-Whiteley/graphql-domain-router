package io.github.chriswhiteley.graphqlrouter.schema;

import io.github.chriswhiteley.graphqlrouter.testsupport.DiscoveryTestSupport;

import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlCapabilities;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class GraphQlSchemaInspectorTest {
    private final GraphQlSchemaInspector inspector = new GraphQlSchemaInspector();
    @Test void extractsCustomRootNamesExtensionsAndMutations() {
        var schema = DiscoveryTestSupport.schema("""
            schema { query: SearchRoot mutation: WriteRoot }
            type Customer { id: ID! name: String }
            type SearchRoot { customer(id: ID!): Customer }
            extend type SearchRoot { customerSearch(term: String!): [Customer!]! }
            type WriteRoot { updateCustomer(id: ID!): Customer }
            """);
        var result = inspector.inspect(schema, "v1", 1, Duration.ofSeconds(90));
        assertEquals(Set.of("customer", "customerSearch"), result.queries());
        assertEquals(Set.of("updateCustomer"), result.mutations());
        assertTrue(result.schemaSdl().contains("Customer"));
        assertDoesNotThrow(() -> inspector.validate(result));
    }
    @Test void noMutationIsAnEmptySetAndSameNameCanExistInBothRoots() {
        var readOnly = inspector.inspect(DiscoveryTestSupport.schema("type Query { ping: String }"),
                "v1", 1, Duration.ofSeconds(90));
        assertEquals(Set.of(), readOnly.mutations());
        var both = inspector.inspect(DiscoveryTestSupport.schema(
                "type Query { ping: String } type Mutation { ping: String }"), "v1", 2, Duration.ofSeconds(90));
        assertEquals(both.queries(), both.mutations());
    }
    @Test void schemaDigestIsStableAcrossRefreshesAndChangesWithContract() {
        var first = inspector.inspect(DiscoveryTestSupport.customers(), "v1", 1, Duration.ofSeconds(90));
        var refresh = inspector.inspect(DiscoveryTestSupport.customers(), "v1", 2, Duration.ofSeconds(90));
        var changed = inspector.inspect(DiscoveryTestSupport.schema("type Query { ping: String }"),
                "v1", 3, Duration.ofSeconds(90));
        assertEquals(first.schemaHash(), refresh.schemaHash());
        assertNotEquals(first.schemaHash(), changed.schemaHash());
    }
    @Test void detectsForgedNamesOrDigest() {
        var good = inspector.inspect(DiscoveryTestSupport.customers(), "v1", 1, Duration.ofSeconds(90));
        var badNames = new GraphQlCapabilities("v1", good.schemaHash(), good.schemaSdl(),
                Set.of("notInSchema"), good.mutations(), 1, 90_000);
        var badHash = new GraphQlCapabilities("v1", "0".repeat(64), good.schemaSdl(),
                good.queries(), good.mutations(), 1, 90_000);
        assertThrows(IllegalArgumentException.class, () -> inspector.validate(badNames));
        assertThrows(IllegalArgumentException.class, () -> inspector.validate(badHash));
    }
    @Test void leaseAndPayloadLimitsAreEnforced() {
        assertThrows(IllegalArgumentException.class, () -> inspector.inspect(
                DiscoveryTestSupport.customers(), "v1", 1, Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> inspector.inspect(
                DiscoveryTestSupport.customers(), "v1", 1, Duration.ofMinutes(6)));
        assertThrows(IllegalArgumentException.class, () -> new GraphQlCapabilities("v1", "a".repeat(64),
                "x".repeat(GraphQlCapabilities.MAX_SCHEMA_LENGTH + 1), Set.of(), Set.of(), 1, 1));
    }
}
