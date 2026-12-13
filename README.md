# GraphQL Domain Router

A separate Java integration project for domain-scoped GraphQL requests over
[Event Router](https://github.com/Chris-Whiteley/event-router).

The intended use case is executing a compatible query over independent datasets
at different levels of a domain hierarchy, then collecting results with their
domain provenance. A service at `commerce` defaults to all matching providers in its
subtree; one at `commerce.us` defaults to the US subtree. Either may narrow to a
descendant. Ancestor and sibling query scopes are rejected.

## Project placement

Keep this as an independent Git repository within the ecosystem directory:

| Repository | Responsibility |
| --- | --- |
| `messaging` | Transport abstractions and implementations |
| `event-router` | Generic event dispatch, discovery and routing |
| `event-router-playgrounds` | Examples exercising the generic router |
| `graphql-domain-router` | GraphQL-specific scope, contracts and adapters |

This project should depend on Event Router artifacts, without becoming a module
of the Event Router parent build. Its GraphQL examples can be added here later.

## Maven modules

The repository root is now a Maven parent/aggregator (`packaging=pom`), with four
child JAR modules. All four use version `0.1.0-SNAPSHOT`; the repository and GitHub
remote are unchanged.

| Module | Current code | Depends on |
| --- | --- | --- |
| `graphql-domain-router-core` | Contracts, domain scope, provider metadata, routing plans, schema inspection and shared lifecycle helper | Event Router core, GraphQL Java |
| `graphql-domain-router-client` | Capability registry, discovery requester and registry-to-planner integration | GraphQL core |
| `graphql-domain-router-server` | Capability advertiser | GraphQL core |
| `graphql-domain-router-micronaut` | Existing assembly helper, discovery example and cross-module integration tests | GraphQL client/server, Event Router Micronaut |

Client and server have no dependency on each other or Micronaut. The shared
lifecycle helper is in an `internal` package and is not an application API.
Core also attaches a test-only fixtures JAR so modules can reuse schema/clock
fixtures without duplicating test helpers or adding runtime dependencies.

The Micronaut module currently hosts the existing framework-neutral assembly
helper used to wire component beans into an application. It does not yet provide
an automatic Micronaut factory. Remote execution and an HTTP gateway are also
future work; this change reorganises the existing discovery implementation.

## Current implementation

- Capability contracts and inspection of real GraphQL Java schemas.
- Startup/periodic advertising and discovery requests through Event Router.
- A leased capability registry using sender identity from the event envelope.
- Domain-scoped recipient planning and a serialized UK/US discovery example.

See [capability discovery and wiring](docs/capability-discovery.md).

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

Choose `graphql-domain-router-server` for provider discovery/advertising, or
`graphql-domain-router-micronaut` for the current combined assembly helper.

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

It demonstrates recipient discovery over an in-memory serialized transport,
not remote GraphQL operation execution. Next add request/reply execution in the
client/server modules, then a GraphQL Kafka/Micronaut playground alongside the
existing generic playground in the separate `event-router-playgrounds` repository.
No new playground or repository is created by this structural change.

## Repository

The public repository is https://github.com/Chris-Whiteley/graphql-domain-router.
Choose a licence before distributing releases; none is assigned by this project.
