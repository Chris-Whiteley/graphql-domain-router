package io.github.chriswhiteley.graphqlrouter.schema;

import graphql.schema.GraphQLObjectType;
import graphql.schema.GraphQLSchema;
import graphql.schema.idl.UnExecutableSchemaGenerator;
import graphql.schema.idl.SchemaParser;
import graphql.schema.idl.SchemaPrinter;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlCapabilities;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Inspects actual schema root types, including custom root names and type extensions. */
public final class GraphQlSchemaInspector {
    public GraphQlCapabilities inspect(GraphQLSchema schema, String version, long advertisedAt, Duration lease) {
        Objects.requireNonNull(schema, "schema");
        var sdl = new SchemaPrinter().print(schema);
        return new GraphQlCapabilities(version, hash(sdl), sdl, fields(schema.getQueryType()),
                fields(schema.getMutationType()), advertisedAt, lease.toMillis());
    }

    /** Checks that names and digest agree with the advertised schema, not just its label. */
    public void validate(GraphQlCapabilities capabilities) {
        if (!hash(capabilities.schemaSdl()).equals(capabilities.schemaHash())) {
            throw new IllegalArgumentException("Schema hash does not match SDL");
        }
        var schema = UnExecutableSchemaGenerator.makeUnExecutableSchema(new SchemaParser().parse(capabilities.schemaSdl()));
        if (!fields(schema.getQueryType()).equals(capabilities.queries())
                || !fields(schema.getMutationType()).equals(capabilities.mutations())) {
            throw new IllegalArgumentException("Advertised names do not match schema root fields");
        }
    }

    private Set<String> fields(GraphQLObjectType type) {
        if (type == null) return Set.of();
        return type.getFieldDefinitions().stream().map(field -> field.getName())
                .filter(name -> !name.startsWith("__")).collect(Collectors.toUnmodifiableSet());
    }

    private String hash(String sdl) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(sdl.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }
}
