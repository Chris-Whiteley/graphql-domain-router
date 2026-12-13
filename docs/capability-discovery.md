# GraphQL capability discovery

This guide describes discovery. The library now also executes remote queries and
collects replies; see query-execution.md. Mutation execution and schema composition
remain out of scope. The separate playground supplies the HTTP demo gateway.

## Components

| Package / component | Responsibility |
| --- | --- |
| `contracts.GraphQlEvents` | Versioned, known advertisement and request event names |
| `contracts.GraphQlCapabilities` | Full schema SDL, its SHA-256 hash, schema version, queries, mutations and lease metadata |
| `schema.GraphQlSchemaInspector` | Inspect a real GraphQL Java schema, including custom root names and extensions; validate received metadata against SDL |
| `server.GraphQlCapabilityAdvertiser` | Advertise on `onStartup`, on discovery requests and periodically; inspect the current schema each time |
| `client.GraphQlCapabilityDiscovery` | Request capabilities on startup and periodically while core routing converges |
| `client.GraphQlCapabilityRegistry` | Receive advertisements through a global event handler, replace older snapshots and expire providers |
| `integration.GraphQlDiscoveryComponents` | Assemble client/provider components for application DI or a BeanSupplier |
| `example.CapabilityDiscoveryExample` | Runnable UK/US example using serialized in-memory transport and real Event Router dispatch |

## Identity and wire contracts

The payload intentionally contains no service ID or domain. The registry reads
`GlobalEvent.getFromServiceId()` and `getFromDomain()`. These describe the current
sending hop. Event Router's registrar populates the global handler with its own
configured service ID/domain. Re-publishing a received event stamps the relay's
identity rather than preserving the original sender as if it were the relay.

Event Router encodes sender ID as `frm` and sender domain as `fdm`. The new field
is optional on the generic envelope for compatibility: older messages decode
with a null domain, and the old two-argument conversion remains available.
GraphQL advertisements without a sender domain are rejected rather than assigned
a guessed scope. Local events have no remote sender envelope. Metadata does not
by itself authenticate a sender; use the existing transport's access controls.

Known event names:

- `graphql.capabilities.advertised.v1`
- `graphql.capabilities.requested.v1`

A request has no payload. An advertisement carries a complete
`GraphQlCapabilities` snapshot. `queries` and `mutations` contain schema root
field names, not client-selected operation names or nested result fields.
The same name may occur once in each root type. Subscriptions are not advertised
in this iteration. Full SDL is included so callers can inspect argument and return
types without implementing another lookup protocol.

The schema inspector uses GraphQL Java 24.5. Schema hashes describe the SDL
printed by this library version; they are contract fingerprints, not an
implementation-independent schema equivalence or compatibility proof. Standard
custom scalar declarations and schema root extensions are handled by GraphQL
Java rather than a homemade parser.

## Wiring into a service

Use the **same configured domain** as Event Router. Identity is stamped by the
existing router global handlers; the advertiser does not configure a second
service ID.

```java
var components = GraphQlDiscoveryComponents.provider(
    new Domain(serviceConfiguration.getDomain()),
    eventDispatcher,
    capability -> capability.schemaVersion().equals("v1"),
    () -> graphQL.getGraphQLSchema(),
    () -> "v1"
);
```

For a client without a local GraphQL schema:

```java
var components = GraphQlDiscoveryComponents.client(
    new Domain(serviceConfiguration.getDomain()),
    eventDispatcher,
    capability -> capability.schemaVersion().equals("v1")
);
```

The example version-only predicate is appropriate for a controlled demonstration.
A shared approved contract can also require its expected schema hash. Applications
supporting multiple contracts should supply the corresponding compatibility
policy; matching a version label alone is not schema compatibility validation.

Expose **each object** returned by `components.eventHandlerBeans()` to Event
Router's existing BeanSupplier, along with the existing router/application beans,
before `Startup.start()` scans handlers. Returning just the wrapper object is not
enough: the router scans methods on beans, not nested objects.

The Micronaut artifact now includes an opt-in factory; see query-execution.md.
The wrapper remains useful for explicit/manual discovery wiring. Do not register
both wrapper components and automatic factory components for the same application.

`onStartup` starts the periodic loops; `onShutdown` closes them. Keep the wrapper
as an application-owned resource and call `close()` on shutdown too if the
application does not emit `onShutdown`. Start is idempotent while running; a
closed component cannot be restarted. The schema supplier must be thread-safe if
the application replaces its schema at runtime.

Defaults in the assembly helper are a 30-second refresh and a 90-second lease.
Individual advertiser/discovery constructors accept configurable intervals and
an injectable Clock for tests. An invalid schema or transient dispatch exception
is logged; it does not permanently stop the scheduled refresh loop.

## Using discovered providers

```java
var scope = QueryScope.resolve(new Domain("commerce"), Optional.empty());
var plan = components.registry().plan(scope, "customerSearch", "v1");
```

The registry converts its active entries to the existing `Provider` metadata.
The planner performs recipient selection; GraphQlClient builds on it to dispatch
operations and collect replies. For read-only queries,
`commerce` includes matching descendants; `commerce.us` can narrow to Texas but
cannot widen to `commerce` or select `commerce.uk`. The registry rejects a plan
whose caller domain differs from its configured domain.

`registry.capabilities(serviceId, domain)` returns the active complete schema and
mutation names for a particular sender. This does not enable mutation execution.

## Lifecycle and compatibility behaviour

Advertisements replace the full previous snapshot for a `(serviceId, domain)`
key. Removed query fields disappear immediately. A newer schema rejected by the
acceptance policy makes that provider ineligible immediately, rather than leaving
its previous accepted contract active until expiry.

For each sender, the advertiser emits monotonically increasing millisecond
timestamps even when successive sends use the same clock tick. The registry
ignores duplicate/older timestamps and does not renew their leases. A newer
advertisement renews a lease from local receipt time. Expired entries are hidden
from snapshots and planning; last-seen metadata remains to reject replayed
snapshots. Therefore the registry is intended for a bounded set of known services,
not unlimited churn without a future tombstone-retention policy.

This first implementation assumes a unique configured service ID per active
provider instance and a reasonably stable provider clock across restarts. It
is not a multi-replica election protocol. A large backwards clock jump may delay
acceptance after restart; incarnation/revision negotiation is future work.
Registry state is in memory and reconstructs through fresh announcements.

Event Router's own handled-event advertisements now refresh after 30 seconds
(checked on the existing five-second retry task), including after successful
sends. This lets newly started services discover the two GraphQL event handlers.
GraphQL requests and advertisements also repeat so startup ordering does not
require an already-complete routing table at `onStartup`. Existing generic
ancestor/descendant routing and sibling isolation remain unchanged; GraphQL query
scope remains the stricter descendants-only rule.

## Running the example

After installing the sibling messaging and updated Event Router artifacts:

```shell
./mvnw install
./mvnw -pl graphql-domain-router-micronaut org.codehaus.mojo:exec-maven-plugin:3.1.1:java \
  -Dexec.mainClass=io.github.chriswhiteley.graphqlrouter.example.CapabilityDiscoveryExample
```

It prints two `customerSearch` recipients at `commerce` and one at `commerce.us`.
The example manually connects the handlers advertised by its three in-memory
nodes, standing in for the transport-specific registrar. Every delivered message
passes through the real event encoder/decoder and annotated global handler.
The schemas are deliberately non-executable: this is a discovery demonstration,
not an example customer database or an HTTP/Kafka deployment.

## Validation

Tests cover sender-domain serialization, old envelopes, configured sender stamping
for both live/restored routes, generic handler refresh, schema inspection and
validation, duplicate/late advertisements, lease expiry, schema replacement,
compatibility policies, annotated discovery through serialized messages, late
client recovery, scope boundaries and startup/shutdown lifecycle.

## Routing boundary

Event Router owns branch eligibility for both capability requests and advertisements,
including restored registration state. GraphQL handlers do not repeat that branch
check. The request handler simply advertises again. The advertisement handler still
requires and validates fromDomain because it must record the sender's domain.
GraphQL query-scope narrowing, schema validation and lease handling remain here.
The advertiser no longer takes a configuredDomain constructor argument because
sender identity and delivery scope are supplied by Event Router.

## Module placement

This repository is a four-module Maven build. Contracts, schema inspection and
routing models are in core; registry/discovery requests are in client; advertising
is in server; assembly, the example and cross-module tests are in micronaut.
The registry/requester imports now use the client package, and advertiser imports
use the server package. The assembly helper's package is unchanged. The subsequent query-execution increment adds opt-in Micronaut DI wiring; see
query-execution.md.
