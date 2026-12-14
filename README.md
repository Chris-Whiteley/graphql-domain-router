# GraphQL Domain Router

A separate Java integration project for domain-scoped GraphQL requests over
[Event Router](https://github.com/Chris-Whiteley/event-router).

The intended use case is executing a compatible query over independent datasets
at different levels of a domain hierarchy, then collecting results with their
domain provenance. A service at `commerce` defaults to all matching providers in its
subtree; one at `commerce.us` defaults to the US subtree. Either may narrow to a
descendant. Ancestor and sibling query scopes are rejected.

## Getting started

Start with the [developer guide](docs/developer-guide.md) for application dependencies,
resource-based schemas, resolver/service classes, Micronaut wiring and client calls.
Copy the [minimal client/provider starter](https://github.com/Chris-Whiteley/event-router-playgrounds/tree/main/graphql-starter)
to begin a new application. Try the [runnable Kafka demos](https://github.com/Chris-Whiteley/event-router-playgrounds/tree/main/graphql-kafka-micronaut)
for Commerce and network monitoring.

## Project placement

Keep this as an independent Git repository within the ecosystem directory:

| Repository | Responsibility |
| --- | --- |
| `messaging` | Transport abstractions and implementations |
| `event-router` | Generic event dispatch, discovery and routing |
| `event-router-playgrounds` | Runnable Event Router and GraphQL applications |
| `graphql-domain-router` | GraphQL-specific scope, contracts and adapters |

This project should depend on Event Router artifacts, without becoming a module
of the Event Router parent build. Runnable GraphQL applications live in the separate playground repository.

## Maven modules

The repository root is now a Maven parent/aggregator (`packaging=pom`), with four
child JAR modules. All four use version `0.1.0-SNAPSHOT`; the repository and GitHub
remote are unchanged.

| Module | Current code | Depends on |
| --- | --- | --- |
| `graphql-domain-router-core` | Contracts, domain scope, provider metadata, routing plans, schema inspection and shared lifecycle helper | Event Router core, GraphQL Java |
| `graphql-domain-router-client` | Capability registry, discovery requester, asynchronous execute API and reply collector | GraphQL core |
| `graphql-domain-router-server` | Capability advertiser and executable GraphQL server adapter | GraphQL core |
| `graphql-domain-router-micronaut` | Opt-in Micronaut factory, lifecycle integration, assembly helper and integration tests | GraphQL client/server, Event Router Micronaut |

Client and server have no dependency on each other or Micronaut. The shared
lifecycle helper is in an `internal` package and is not an application API.
Core also attaches a test-only fixtures JAR so modules can reuse schema/clock
fixtures without duplicating test helpers or adding runtime dependencies.

The Micronaut module now provides opt-in client/provider bean wiring. Providers
supply a real GraphQL engine; they do not need an HTTP server. The existing
framework-neutral discovery assembly helper is also retained.

## Current implementation

- Capability contracts, schema inspection and leased discovery through Event Router.
- Shared domain-scoped recipient planning, including complete multi-root queries.
- `GraphQlClient.execute` with variables/operation names and correlated multi-provider replies.
- GraphQL Java server validation/execution and normal GraphQL error propagation.
- Deadlines, partial results, duplicate/late reply handling and shutdown cleanup.
- Commerce and network-monitoring Kafka demos in the separate playground repository.

Queries are enabled. Mutations/subscriptions are rejected for now; cross-provider
field composition and automatic remote retries are not implemented.

See [query execution](docs/query-execution.md) and
[capability discovery](docs/capability-discovery.md).

## Build

Java 21 and Maven 3.9.9 (via the wrapper) are required. First install the sibling
messaging and updated Event Router artifacts, then build from this repository:

```shell
cd ../messaging
./mvnw install
cd ../event-router
./mvnw install
cd ../graphql-domain-router
./mvnw clean verify
```

To build a particular module and its prerequisites:

```shell
./mvnw -pl graphql-domain-router-client -am verify
```

Use `./mvnw install` to make all child artifacts available to other projects.
The initial build needs Maven Central access unless dependencies are cached.
The core test-fixtures JAR is attached during `process-test-classes`, so a
reactor `test` build also resolves downstream test fixtures.

## Application dependencies

The old root artifact `io.github.chriswhiteley:graphql-domain-router` is now a POM,
not the application library JAR. Choose the appropriate child artifact:

```xml
<dependency>
    <groupId>io.github.chriswhiteley</groupId>
    <artifactId>graphql-domain-router-client</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Choose `graphql-domain-router-server` for provider discovery/advertising and execution, or
`graphql-domain-router-micronaut` for automatic application wiring and lifecycle integration.

Discovery classes now live in `io.github.chriswhiteley.graphqlrouter.client`
and `.server` respectively. Shared schema tools remain in `.schema`; contracts,
models and the assembly helper retain their existing packages.

## Example and next steps

After `./mvnw install`, run the existing discovery example from its new module:

```shell
./mvnw -pl graphql-domain-router-micronaut \
  org.codehaus.mojo:exec-maven-plugin:3.1.1:java \
  -Dexec.mainClass=io.github.chriswhiteley.graphqlrouter.example.CapabilityDiscoveryExample
```

This older in-memory example demonstrates discovery only. Real query execution
is now covered by the client/server integration tests and the
`event-router-playgrounds/graphql-kafka-micronaut` gateway/headless-provider demos.
The next operation feature is explicitly targeted mutations; those remain disabled.

## Repository

The public repository is https://github.com/Chris-Whiteley/graphql-domain-router.
Choose a licence before distributing releases; none is assigned by this project.
