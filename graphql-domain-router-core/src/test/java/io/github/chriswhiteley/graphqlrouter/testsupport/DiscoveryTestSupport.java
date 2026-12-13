package io.github.chriswhiteley.graphqlrouter.testsupport;

import graphql.schema.GraphQLSchema;
import graphql.schema.idl.UnExecutableSchemaGenerator;
import graphql.schema.idl.SchemaParser;
import java.time.*;

public final class DiscoveryTestSupport {
    public static GraphQLSchema schema(String sdl) {
        return UnExecutableSchemaGenerator.makeUnExecutableSchema(new SchemaParser().parse(sdl));
    }
    public static GraphQLSchema customers() {
        return schema("type Query { customer(id: ID!): String customerSearch(term: String!): [String!]! } "
                + "type Mutation { updateCustomer(id: ID!): Boolean }");
    }
    public static final class MutableClock extends Clock {
        public long now = 1_000;
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return Instant.ofEpochMilli(now); }
        public long millis() { return now; }
    }
}
