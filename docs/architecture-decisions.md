# Initial architecture decisions

## Independent repository

Name: `graphql-domain-router`. Group: `io.github.chriswhiteley`.
Place it alongside `event-router`, `messaging` and `event-router-playgrounds`.
Use Java 21 and Maven to match the ecosystem. Keep the initial build independent
of unpublished ecosystem dependencies; activate the integration dependency when
building the actual adapter.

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
