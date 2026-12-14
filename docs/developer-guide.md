# Developer guide: adding a GraphQL client or provider

GraphQL Domain Router executes a query against matching services within a domain
subtree and returns one outcome per provider. It is useful when independent
regional or organisational datasets expose compatible GraphQL queries. It does
not combine fields from different services into one federated schema.

For a small application to copy, use the [client/provider starter](https://github.com/Chris-Whiteley/event-router-playgrounds/tree/main/graphql-starter).
It includes an independent Maven parent, wrapper, resource-based schema, separate
resolvers/services and Kafka run instructions.

For larger scenarios, use the [runnable Commerce and network demos](https://github.com/Chris-Whiteley/event-router-playgrounds/tree/main/graphql-kafka-micronaut).
For protocol and collector details, see [query execution](query-execution.md).

## Prerequisites and dependencies

Use Java 21, Maven and a shared messaging transport. The examples use Micronaut
4.2.1, GraphQL Java 24.5 and Kafka. Install the sibling Messaging, Event Router
and GraphQL Domain Router artifacts locally using the root README build steps.
The current project artifacts are not assumed to be available from Maven Central.

In an existing Micronaut application, add:

```xml
<dependency>
    <groupId>io.github.chriswhiteley</groupId>
    <artifactId>graphql-domain-router-micronaut</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
<dependency>
    <groupId>io.github.chriswhiteley</groupId>
    <artifactId>event-router-kafka-micronaut</artifactId>
    <version>1.0.0</version>
</dependency>
```

Keep your application's Micronaut BOM and annotation processor configured. YAML
configuration requires SnakeYAML at runtime. The runnable provider POM supplies
a working reference for these application dependencies. Neither the GraphQL
client nor provider requires an HTTP server; an HTTP gateway is optional.

## Provider: schema, service, resolvers and assembly

A provider currently supplies **one GraphQL bean**, representing one executable
schema. That schema can contain many types, queries and resolvers and can be
assembled from multiple SDL files. Do not create a GraphQL bean per resolver.

Recommended structure:

| File/class | Responsibility |
| --- | --- |
| src/main/resources/graphql/customers.graphqls | Public GraphQL contract |
| CustomerService | Business rules and data access |
| CustomerResolvers | Adapt GraphQL arguments to service calls |
| CustomerGraphQlFactory | Load SDL, wire fields and provide the engine bean |

For example, customers.graphqls:

```graphql
type Query {
    greeting(name: String!): String!
}
```

An ordinary application service:

```java
package example;

import jakarta.inject.Singleton;

@Singleton
public class CustomerService {
    public String greeting(String name) {
        return "Hello " + name;
    }
}
```

A separate resolver bean:

```java
package example;

import graphql.schema.DataFetchingEnvironment;
import jakarta.inject.Singleton;

@Singleton
public class CustomerResolvers {
    private final CustomerService customers;

    public CustomerResolvers(CustomerService customers) {
        this.customers = customers;
    }

    public String greeting(DataFetchingEnvironment environment) {
        return customers.greeting(environment.getArgument("name"));
    }
}
```

Application assembly:

```java
package example;

import graphql.GraphQL;
import graphql.schema.idl.RuntimeWiring;
import graphql.schema.idl.SchemaGenerator;
import graphql.schema.idl.SchemaParser;
import io.micronaut.context.annotation.Factory;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

@Factory
public class CustomerGraphQlFactory {
    @Singleton
    GraphQL graphQL(CustomerResolvers resolvers) {
        var stream = getClass().getResourceAsStream("/graphql/customers.graphqls");
        if (stream == null) throw new IllegalStateException("Missing customers.graphqls");
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            var schema = new SchemaParser().parse(reader);
            var wiring = RuntimeWiring.newRuntimeWiring()
                .type("Query", type -> type.dataFetcher("greeting", resolvers::greeting))
                .build();
            return GraphQL.newGraphQL(
                new SchemaGenerator().makeExecutableSchema(schema, wiring)
            ).build();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
```

Use classpath streams rather than filesystem paths so resources work inside JARs.
For a larger contract, parse several resources and merge their
TypeDefinitionRegistry objects before calling makeExecutableSchema.

Provider application.yml:

```yaml
event-router:
  service:
    id: customer-service-uk
    domain: commerce.uk
  kafka:
    bootstrap-servers: localhost:9092

graphql-domain-router:
  enabled: true
  schema-version: v1
  client:
    enabled: false
```

Every running service needs a unique service ID and its own domain. Once the
Micronaut application starts, the integration advertises the engine's schema and
capabilities and installs the execution handler automatically. Developers do not
write capability event handlers or Kafka consumers for GraphQL requests.

GraphQL Java owns schema/argument validation and resolver execution. Application
services own business rules; applications supply their error handling and access
control. The advertised schema version defaults to v1. Execution pins the actual
provider schema hash from discovery; a changed schema can require discovery refresh.

## Client: inject and execute

Use a distinct identity, with a domain that includes the providers you need:

```yaml
event-router:
  service:
    id: customer-client
    domain: commerce
  kafka:
    bootstrap-servers: localhost:9092

graphql-domain-router:
  enabled: true
  schema-version: v1
  client:
    enabled: true
```

Then inject the client into an application bean:

```java
package example;

import io.github.chriswhiteley.graphqlrouter.client.GraphQlClient;
import io.github.chriswhiteley.graphqlrouter.execution.ExecutionOptions;
import io.github.chriswhiteley.graphqlrouter.execution.GraphQlExecutionResults;
import io.github.chriswhiteley.graphqlrouter.execution.GraphQlRequest;
import jakarta.inject.Singleton;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Singleton
public class CustomerQueries {
    private final GraphQlClient client;

    public CustomerQueries(GraphQlClient client) {
        this.client = client;
    }

    public CompletableFuture<GraphQlExecutionResults> greeting(String name) {
        var request = new GraphQlRequest(
            "query Greet($name: String!) { greeting(name: $name) }",
            Map.of("name", name),
            "Greet"
        );
        return client.execute(request, ExecutionOptions.defaults());
    }
}
```

Defaults mean the client's domain subtree, a three-second timeout and version v1.
To select only a smaller subtree, construct ExecutionOptions using
Optional.of(new Domain("commerce.uk")), a Duration and the schema version.
A service can be both a client and provider by enabling the client role and
providing its GraphQL bean.

| Configured client domain | Requested scope | Outcome |
| --- | --- | --- |
| commerce | omitted | Matching providers across commerce and descendants |
| commerce | commerce.us | Matching US providers and descendants |
| commerce.us | commerce.us.texas | Matching Texas providers and descendants |
| commerce.us | commerce or commerce.uk | Rejected scope |

Routing matches actual root field names, not operation names or aliases. Each
selected provider must advertise all requested root fields at the selected version.
The framework does not distribute different fields to different provider schemas.

## Reading results correctly

The returned future completes with GraphQlExecutionResults. Its results list has
one ProviderExecutionResult per provider selected when the request began. Each
entry retains serviceId, domain, status and the original GraphQL response map.

- COMPLETED: a response arrived; inspect response.errors as well as response.data.
- TIMEOUT: no response arrived before the deadline; other providers can still succeed.
- UNAVAILABLE: the provider has no registered route or dispatch failed locally.
- REJECTED / EXECUTION_FAILURE: inspect failureCode and failureMessage.
- CLIENT_CLOSED: shutdown ended a pending operation.

NO_PROVIDER at aggregate level means no matching provider was discovered. Invalid
client scopes/documents and unsupported operation types fail the future before
dispatch. See the execution guide for full outcome and lifecycle semantics.

Preserve explicit JSON nulls at any HTTP boundary. For a Micronaut Jackson gateway:

```yaml
jackson:
  serialization-inclusion: ALWAYS
```

A resolver failure can produce data:null; validation errors before execution can
omit data entirely. Do not insert data:null into every error response or remove
null-valued fields from valid GraphQL responses.

## Startup, troubleshooting and current limits

Discovery is asynchronous. Allow the underlying Event Router global handler
registration to converge (roughly 30 seconds in the demo); schema discovery and
execution route readiness are separate. The demo's GET /providers shows a ready
flag. This endpoint is application code, not a built-in library HTTP endpoint.
Do not treat an immediately empty registry as proof that providers failed.

| Symptom | Check |
| --- | --- |
| NO_PROVIDER | Startup discovery, scope, required root fields and schema version |
| UNAVAILABLE / NO_ROUTE | Event Router execution-handler registration |
| TIMEOUT | Broker connectivity, reply route, resolver duration and deadline |
| SCHEMA_CHANGED | Refresh discovery after replacing the executable schema |
| Kafka reports bootstrap address 9092 | Pass the full host:port explicitly, e.g. KAFKA_BOOTSTRAP_SERVERS=localhost:9092 in the demo launcher |
| Missing data:null in HTTP output | Gateway Jackson inclusion setting |

Queries execute today. Mutations and subscriptions are rejected even if metadata
advertises them. There is no automatic retry, cross-schema composition or promise
that a client timeout cancels remote work. Micronaut manages library bean shutdown.
For another Java framework, use the client/server modules with explicit component
and lifecycle wiring; automatic configuration currently targets Micronaut.

The demo's POST /queries is a custom multi-provider aggregation API, not a standard
GraphQL-over-HTTP endpoint. A Java backend can use GraphQlClient directly without
that gateway. Follow the [demo run guide](https://github.com/Chris-Whiteley/event-router-playgrounds/tree/main/graphql-kafka-micronaut)
for Docker/Kafka launch commands and [manual checks](https://github.com/Chris-Whiteley/event-router-playgrounds/blob/main/graphql-kafka-micronaut/manual-testing.md)
for domain selection, resolver errors and partial timeouts.
