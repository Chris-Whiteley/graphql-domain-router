package io.github.chriswhiteley.graphqlrouter.discovery;

import graphql.schema.GraphQLSchema;
import graphql.schema.idl.UnExecutableSchemaGenerator;
import graphql.schema.idl.SchemaParser;
import java.time.*;

final class DiscoveryTestSupport {
    static GraphQLSchema schema(String sdl) {
        return UnExecutableSchemaGenerator.makeUnExecutableSchema(new SchemaParser().parse(sdl));
    }
    static GraphQLSchema customers() {
        return schema("type Query { customer(id: ID!): String customerSearch(term: String!): [String!]! } "
                + "type Mutation { updateCustomer(id: ID!): Boolean }");
    }
    static final class MutableClock extends Clock {
        long now = 1_000;
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return Instant.ofEpochMilli(now); }
        public long millis() { return now; }
    }
}
