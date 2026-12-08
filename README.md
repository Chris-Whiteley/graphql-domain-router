# GraphQL Domain Router

A separate Java integration project for domain-scoped GraphQL requests over
[Event Router](https://github.com/Chris-Whiteley/event-router).

The intended use case is executing a compatible query over independent datasets
at different levels of a domain hierarchy, then collecting results with their
domain provenance. A service at `root` defaults to all matching providers in its
subtree; one at `root.us` defaults to the US subtree. Either may narrow to a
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

This is an initial scaffold, not a running GraphQL server. GraphQL parsing,
schema validation, provider discovery integration, Kafka transport, HTTP gateway,
replica selection and correlated response collection are not implemented yet.
The planner accepts an already validated root field; schema-version equality
alone does not perform schema compatibility validation. Configured caller domain
must come from trusted service configuration, never the incoming request.

## Build

```shell
./mvnw verify
```

The wrapper was copied from the existing Event Router project and configured
for Maven 3.9.9. Java 21 is required. The first build requires Maven Central access
unless all dependencies are already cached.

An optional `event-router` Maven profile declares the existing ecosystem
dependency for future adapter development. It is not needed by the current code:

```shell
# First install messaging and Event Router from their respective repositories.
./mvnw -Pevent-router verify
```

## Next steps

1. Define GraphQL request/reply contracts and map provider capabilities to router events.
2. Integrate discovery with schema validation and explicit directional target selection.
3. Dispatch to a frozen recipient plan; collect correlated replies with deadlines.
4. Add compatible UK and US query providers and an HTTP GraphQL gateway.
5. Exercise partial failures, duplicates, replica handling and unauthorised scopes.
6. Compare the same domain aggregation using direct HTTP calls.

Begin with read-only queries. Mutation execution needs explicit ownership and
idempotency decisions before it is enabled.

See [the design proposal](docs/design.md) and [architecture decisions](docs/architecture-decisions.md).

## Publishing

The intended GitHub repository name is `graphql-domain-router`. No remote should
be assumed to exist until its creation is verified. With an authenticated GitHub
CLI, create a private repository and push this initial commit:

```shell
gh repo create graphql-domain-router --private --source=. --remote=origin --push
```

Choose a licence before a public release; this scaffold does not assign one.
