package io.github.chriswhiteley.graphqlrouter.contracts;

/** Versioned wire names shared by GraphQL participants. */
public final class GraphQlEvents {
    public static final String CAPABILITIES_ADVERTISED = "graphql.capabilities.advertised.v1";
    public static final String CAPABILITIES_REQUESTED = "graphql.capabilities.requested.v1";
    private GraphQlEvents() {}
}
