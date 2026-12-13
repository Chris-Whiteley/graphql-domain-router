# Initial architecture decisions

## Independent repository

Name: `graphql-domain-router`. Group: `io.github.chriswhiteley`.
Place it alongside `event-router`, `messaging` and `event-router-playgrounds`.
Use Java 21 and Maven to match the ecosystem. Use a required dependency on event-router-core for the shared Domain value type.
Install the sibling messaging and Event Router artifacts before a standalone build.

## Directional query scope

The existing generic router supports routing between ancestors and descendants.
GraphQL queries follow a stricter policy: a caller's configured domain is its
maximum subtree, with optional narrowing to a descendant. Provider eligibility
uses a directional, segment-aware comparison. This does not change generic
event routing and does not replace authentication or field-level authorisation.

## Routing and execution boundaries

The current planner selects logical recipients from approved metadata; it does
not parse or execute GraphQL. A future GraphQL integration must validate the
document, handle aliases/fragments and operation selection, and establish schema
compatibility before invoking the planner. Unsupported multi-provider field
composition must be rejected until an execution strategy exists.

## Expected outcomes

Plans are immutable snapshots of intended logical recipients. Their size is an
expected outcome count, not a guarantee of replies. Actual dispatch must use
those same recipients rather than repeat discovery. A future collector must
handle missing replies, duplicates, failures and deadlines. Discovery metadata
must resolve replicas before planning.

## Initial scope

Implement read-only domain query fan-out first. Keep cross-service entity joins,
subscriptions, global pagination and cross-domain writes as future decisions.

## Shared domain value type

Domain lives in event-router-core and validates new typed callers. Its contains
method is directional; isInSameBranch is symmetric. Existing string message
fields, service configuration and blank domainInContext behaviour remain
compatible. The legacy RemoteHandler string method delegates to the shared
compatibility helper without imposing new validation on existing wire values.
GraphQL keeps its own stricter query scope policy. Examples use commerce,
commerce.uk and commerce.us to match the Kafka Micronaut playground.

## Sender identity and capability discovery

Keep service ID and sender domain in Event Router's generic GlobalEvent envelope.
GraphQL capabilities contain schema version/hash/SDL, root query and mutation
names, refresh timestamp and lease duration. Advertisements are full replacement
snapshots. Registry state is derived from received events, rather than a separate
manually maintained provider catalogue. Reuse the generic router for delivery;
keep schema inspection and compatibility policy in the GraphQL integration.

The framework-neutral assembly exposes its component beans explicitly. Micronaut
auto-configuration and Kafka deployment examples are separate future additions.

## Four-module build

The root graphql-domain-router artifact is a parent POM, retaining repository-wide
version 0.1.0-SNAPSHOT. Core owns shared contracts, schema inspection, routing
models and the internal periodic task. Client owns the registry and discovery
requester. Server owns advertising. Client and server depend only on core, never
on each other. Micronaut depends on both and hosts existing assembly and integration
examples. No new runtime feature or Kafka playground is implied by this change.
Core attaches test fixtures during process-test-classes for downstream test builds.

## Query execution increment

Execution contracts and operation parsing live in core. Client owns the async
execute API, frozen manifests and reply collection. Server owns executable engine
invocation and typed replies. Micronaut now supplies opt-in bean/lifecycle wiring.
Queries require one complete compatible operation per provider; no cross-schema
composition occurs. Mutations are rejected at both boundaries until explicit
single-owner targeting/idempotency policy is added.
