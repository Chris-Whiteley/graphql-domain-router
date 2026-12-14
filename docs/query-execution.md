# Remote query execution

For step-by-step application setup, start with the [developer guide](developer-guide.md).

The client and server modules now implement read-only GraphQL request/reply over
Event Router. No Kafka or HTTP dependency is introduced into either module.
The Micronaut adapter provides opt-in application wiring. The separate playground
provides Kafka delivery and an HTTP-facing aggregation API.

## Java API

```java
var request = new GraphQlRequest(
    "query Search($term: String!) { customerSearch(term: $term) { id name } }",
    Map.of("term", "Chris"),
    "Search"
);
var options = new ExecutionOptions(
    Optional.of(new Domain("commerce.uk")), Duration.ofSeconds(3), "v1"
);
CompletableFuture<GraphQlExecutionResults> pending = client.execute(request, options);
```

An omitted domain defaults to the configured client domain and includes its
subtree. Scope can narrow, never widen or select a sibling. A request is routed
to providers of the selected schema version that advertise **every** selected
root field. The shared QueryRoutingPlanner now supports a set of root fields.
We do not split one operation across different schemas or join their entities.
Client-chosen operation names and aliases are not capability names. Root-level
fragments are expanded; cyclic/missing fragments and ambiguous operation
selection are rejected. Server-side GraphQL validation remains authoritative.

The current release accepts queries only. Mutations and subscriptions are
rejected at both the client boundary and server adapter. Mutation metadata can
still be advertised; it does not enable execution. Introspection-only operations
are not discoverable through advertised query-field routing; callers can obtain
the provider's full SDL from the capability registry instead.

## Contracts and delivery

The versioned execution event names are:

- `graphql.execution.requested.v1`
- `graphql.execution.replied.v1`

ExecutionRequest contains request ID, document/variables/operation name, expected
schema hash and deadline. ExecutionReply contains that request ID and either a
GraphQL response specification or an explicit integration failure. Neither
payload duplicates sender service ID or domain; those come from GlobalEvent.
The server sends its reply specifically to the requesting service ID, through
Event Router. Client and provider therefore both need their global handlers to
be discovered before normal request/reply delivery is ready.

Client registration precedes publishing, including timeout registration, so a
synchronous fast reply cannot arrive before its collector exists. Recipient
identity and advertised schema hashes are frozen from one registry snapshot.
Later discoveries do not enlarge an in-flight request. An absent registered
execution route produces an UNAVAILABLE/NO_ROUTE outcome; failed or lost broker
delivery may instead become a timeout. Delivery is not an acknowledgement of
execution, and there is no automatic retry policy in this client.

The collector checks request ID plus sender service ID/domain against the frozen
manifest. Duplicates, unplanned senders and late replies cannot add/replace
completed results. The returned result list is deterministic and retains service
and domain provenance. Variables and response JSON structures are immutable
snapshots that preserve explicit nulls.

## Results and errors

GraphQlExecutionResults contains one ProviderExecutionResult for each intended
provider. A zero-recipient plan returns an empty list with failureCode NO_PROVIDER.
Malformed documents, unsupported operation types and invalid client scopes fail
the returned CompletableFuture before dispatch.

| Provider status | Meaning |
| --- | --- |
| COMPLETED | A GraphQL response arrived; inspect its standard data/errors/extensions |
| TIMEOUT | No reply was collected before the client deadline |
| UNAVAILABLE | The target is not currently routable or local dispatch failed |
| REJECTED | Server refused the operation, for example stale schema, expired deadline or mutation |
| EXECUTION_FAILURE | Execution could not produce a normal GraphQL response |
| CLIENT_CLOSED | Client shutdown completed an outstanding target outcome |

A GraphQL validation error remains a normal GraphQL response (usually errors and
no data). Resolver errors can include partial data or data:null, plus error
paths and locations. The server serializes GraphQL Java's ExecutionResult via
its specification representation instead of passing Java exception objects.
Application resolvers still own business validation and authorization, and the
application supplies its configured GraphQL engine/error handling.

The server checks that the current executable schema hash matches the advertised
contract. It uses bounded admission (64 concurrent operations) and virtual threads
so synchronous resolvers do not block the Event Router's request-handler queue.
Schema changes require discovery refresh. Expired requests are refused before
execution. Deadlines assume reasonably aligned clocks between services.

A client timeout or CompletableFuture cancellation does **not** guarantee that
remote resolvers stopped. Cancellation removes local pending state; late server
replies are ignored. Server shutdown interrupts owned worker threads, but custom
asynchronous resolver futures may have their own lifecycle.

## Micronaut configuration

Include graphql-domain-router-micronaut and the appropriate Event Router transport
integration, then enable:

```yaml
graphql-domain-router:
  enabled: true
  schema-version: v1
  refresh-interval: 3s
  lease: 15s
  client:
    enabled: true
```

The factory creates registry, discovery requester and GraphQlClient when the
client role is enabled. Providing a GraphQL bean also creates the advertiser and
GraphQlServer. A headless provider can set client.enabled:false and provide only
that executable engine. The factory beans are visible to Event Router's existing
handler scanner. DI destruction closes resources, and a shutdown listener emits
the router's onShutdown event.

The default acceptance policy pins the configured version label; schema metadata
is validated and execution also pins the provider-specific hash. Applications
needing a stricter common cross-provider contract can supply manual registry
wiring with a schema-hash acceptance predicate. Cross-schema result composition
is not performed.

Tests exercise actual GraphQL engines and serialized Event Router envelopes, plus
Micronaut client/provider bean creation and lifecycle without a Kafka broker.
See the event-router-playgrounds/graphql-kafka-micronaut guide for Commerce and
network-monitoring gateway/headless-worker demonstrations.
