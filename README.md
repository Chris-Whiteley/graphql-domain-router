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

## Current implementation

- Java 21 Maven project with a Maven wrapper.
- Domain validation and explicit descendant-only query scope.
- Capability/schema-version selection from supplied logical provider metadata.
- Immutable intended-recipient plans, duplicate suppression and conflict detection.
- Unit tests for scope boundaries and recipient selection.

Capability discovery is now implemented: schema inspection, versioned contracts,
startup/periodic advertising, discovery requests, a leased registry, and planner
integration. Sender identity comes from the Event Router envelope. See
[capability discovery and wiring](docs/capability-discovery.md) for the component
layout, application wiring and runnable UK/US in-memory example.

This is not yet a running GraphQL gateway. Remote operation execution, correlated
response collection, HTTP serving, replica selection and cross-service field
composition remain to be implemented. Advertised mutations are metadata only.

## Build

```shell
./mvnw verify
```

The wrapper was copied from the existing Event Router project and configured
for Maven 3.9.9. Java 21 is required. The first build requires Maven Central access
unless all dependencies are already cached.

`Domain` is supplied by `event-router-core`, a required dependency. Install the
sibling ecosystem artifacts before building this project independently:

```shell
cd ../messaging
./mvnw install
cd ../event-router
./mvnw install
cd ../graphql-domain-router
./mvnw verify
```

A newly built Event Router core is required; an older locally cached 1.0.0 JAR
will not contain the shared Domain type. Domain names are case-sensitive and
`commerce` is an example top-level name, not a reserved keyword.

## Next steps

1. Add the remote query request/reply contracts and executor.
2. Dispatch to the frozen recipient plan and collect correlated replies with deadlines.
3. Connect executable UK/US providers and an HTTP GraphQL gateway.
4. Exercise partial failures and compare the same aggregation using direct HTTP calls.

Capability discovery can be wired to the existing router through the
framework-neutral components documented in [the wiring guide](docs/capability-discovery.md).
Begin with read-only execution; mutation ownership and idempotency remain separate decisions.

## Repository

The public repository is https://github.com/Chris-Whiteley/graphql-domain-router.
Choose a licence before distributing releases; none is assigned by this project.
