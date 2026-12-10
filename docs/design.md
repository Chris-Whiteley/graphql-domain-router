# GraphQL Domain Router — initial proposal

Status: design proposal, 8 December 2026. This records Chris Whiteley's description in this conversation; it is not a recovered earlier agreement. The initial local folder contained no implementation; subsequent review located the actual ecosystem at /Users/chriswhiteley/projects/java/event-router-ecosystem. The domain policy below incorporates Chris’s clarification and distinguishes it from current generic routing behaviour.

## Purpose and users

Build a separate Java integration module/application that uses Event Router to discover GraphQL providers, select domains and collect replies. Its strongest use case is a shared query contract deployed over independent datasets: for example, a global support application searching UK and US customer services, or a multi-tenant operational dashboard querying authorised tenants.

The value proposition is domain-aware discovery and request/reply aggregation over existing routing infrastructure. GraphQL supplies typed queries and client-selected fields; Event Router supplies the proposed delivery mechanism. Neither multi-service routing nor aggregation is unique to this approach.

## Conventional GraphQL

GraphQL defines a query language, type system and execution semantics. It is transport agnostic, though HTTP is common. A client usually posts a document, variables and optional operationName to /graphql. Resolvers obtain data from databases or downstream services. Calling GraphQL over HTTP is not the same as using a REST API.

A federation gateway, such as Apollo Router, composes service schemas, plans which services to call and assembles a response. This is an established solution for joining different parts of a graph. Our first proposal instead executes a complete compatible operation independently in selected data domains. Cross-service entity joins and general federation planning are out of scope initially.

## Proposed architecture

1. A provider adapter announces its logical service, instance, domain, supported root fields, schema identifier/version/hash, contract reference and lease expiry. Announcements are authenticated. Registration renewals and expiry remove stale providers; newly started consumers need an initial snapshot or replay, not only future broadcasts.
2. A gateway accepts ordinary GraphQL-over-HTTP requests. It exposes a small explicit aggregation schema and uses GraphQL execution/resolvers to invoke remote providers. Standard browser clients need no knowledge of the internal messaging transport.
3. The adapter validates the operation and requested domain scope. An omitted domain defaults to the caller service’s configured domain and includes compatible providers in that subtree. A root-domain caller therefore reaches all matching descendant domains by default. An explicit scope may be the caller’s own domain or a descendant, never an ancestor or sibling. Domain scope does not replace authentication or authorisation.
4. Before dispatch it freezes a target manifest containing logical recipients and selected instances. Replicas of the same service/domain are alternatives for load balancing, not extra independent data sources.
5. Event Router carries correlated requests and replies. The collector records one terminal outcome per logical target: success, GraphQL errors, transport failure or timeout. Late replies and duplicates do not change a completed result.
6. The gateway returns one schema-defined result with domain provenance and explicit per-domain status. Internal reply streams can be explored later; arbitrary multiple HTTP response bodies are not a normal GraphQL response contract.

Suggested separate components: provider adapter, gateway/collector, routing contracts, and UK/US sample services. Call this a GraphQL integration or adapter. Reserve “plugin” for an actual extension mechanism supported by Event Router. Keep GraphQL schema and execution concerns outside its generic core. A future separate repository could be called graphql-domain-router; no repository or dependency has been created by this proposal.

## Domain hierarchy and verified router behaviour

Every participating service declares its domain. For GraphQL query scope, let C be that configured caller domain and S be the requested scope (default C). Permit S only when S equals C or starts with C + ".". A provider domain P is eligible only when P equals S or starts with S + ".", in addition to capability and authorisation checks. Compare complete path segments: commerce.us must not match commerce.usa. These examples use the literal named commerce domain, not a blank string.

| Caller domain | Requested scope | Query scope |
| --- | --- | --- |
| commerce | omitted | Matching providers at commerce and throughout its descendants, including UK and US |
| commerce | commerce.us | US subtree, including Texas and California |
| commerce.us | omitted | US subtree |
| commerce.us | commerce.us.texas | Texas subtree |
| commerce.us | commerce or commerce.uk | Reject widening or sibling selection |
| commerce.us.texas | commerce.us | Reject widening to a parent |

Reviewed ecosystem sources:

- event-router-playgrounds/kafka-micronaut/README.md demonstrates commerce.uk Orders, commerce.us Billing, and commerce Audit. Siblings do not route directly; parent Audit fans out to both children. Child Orders also routes upward to Audit.
- event-router-core RemoteHandler.domainsInSameBranch checks equality or ancestry in either direction. HandlersRegistrar uses it for incoming capability updates. This establishes branch routing, not a descendants-only query rule.
- EventDispatcher.handlerInContext accepts all registered remote routes when domainInContext is blank; otherwise it uses that same symmetric branch check. Explicit destinationServices takes precedence over the context filter, and local handlers are always eligible.
- Therefore the GraphQL adapter must validate its configured caller scope and apply a directional provider filter before choosing explicit destinations. Simply passing domainInContext is insufficient to enforce the GraphQL policy, and is not an authorisation boundary.
- EventDispatcher.generateDispatchNote can inspect currently matching endpoints/services without dispatching; DispatchNote records local endpoints and remote service IDs. This is a useful starting point for expected recipients, but preview and dispatch are separate operations and do not freeze an atomic recipient snapshot. The adapter still needs a stable manifest and correlated reply collector.
- docs/handler-discovery-lifecycle.md confirms advertisements already contain service ID, domain and global event names. It documents startup-order gaps and discusses expiry, reconciliation and instance subscriptions as work to resolve. GraphQL schema metadata, leases and correlated response aggregation remain proposed additions.

This review inspected documentation and relevant Java source; it did not run the playground or establish runtime delivery guarantees. Existing generic child-to-parent event routing need not change to introduce a stricter GraphQL query scope.

## Example public contract

```graphql
query SearchAcrossDomains($term: String!, $domains: [Domain!]!) {
  customerSearch(term: $term, domains: $domains) {
    domain
    status
    customers { id name }
    failures { code message }
  }
}
```

For domains UK and US, the gateway invokes the downstream customer search operation once per selected domain. The outer schema declares the list and status fields. The gateway maps downstream results through GraphQL execution so the public selection set, aliases, nullability and errors remain valid. A US timeout can produce a successful UK entry and a US TIMEOUT entry. Authentication or validation errors may still appear as ordinary top-level GraphQL errors.

Domain labels are illustrative; they are not schema federation subgraphs. Multi-domain reads do not imply a consistent global snapshot. IDs need domain provenance, and any global sorting, pagination, deduplication and totals need explicit semantics.

## Discovery and correct routing

“Names of queries” should mean schema root fields such as Query.customer or Mutation.updateCustomer. A client operation name such as FindCustomer is chosen by the client and is not a reliable service capability. Parse GraphQL documents; do not route with string matching. Respect aliases, fragments, variables, directives and operation selection.

Root field names alone cannot prove compatibility. Input types, output types, nested fields and nullability matter. Initially use one approved versioned schema shared across providers, with root-field metadata for discovery. Announcements may carry a schema hash and an authenticated reference to schema SDL rather than broadcasting the whole schema repeatedly. Reject incompatible registrations. Arbitrary multi-root operations spanning different provider contracts need planning; the first version should reject unsupported operations explicitly.

## Response count and completion

Discovery tells us the number of intended logical recipients at dispatch time, not the number of responses guaranteed to arrive. A service may fail immediately after announcing itself. A manifest such as [customer-service/UK, customer-service/US] establishes two expected outcomes. New registrations do not enlarge an in-flight request. Count unique target outcomes, not raw messages. A request deadline guarantees bounded waiting; zero matching targets is an explicit outcome. Registry consistency limits how completely a manifest represents the live system.

Suggested request metadata: request/correlation ID, selected target, domain scope, schema version, operation document, operationName, variables, deadline and delegated security context. Replies identify request, target, domain and GraphQL data/errors. Do not place credentials or sensitive query variables in routine logs.

## Queries and mutations

Start with read-only queries. Mutations require explicit single-domain/single-owner routing. Never broadcast an ordinary mutation to all subscribers. Delivery retries can duplicate side effects; require provider-side durable idempotency before automatic retries. A timeout may mean the write completed but its reply was lost. Preserve serial execution of top-level mutation fields where supported. GraphQL serial mutation execution is not a distributed transaction; a multi-domain write workflow would require a separate explicit design.

## Comparison

| Approach | Fits well | Tradeoff |
| --- | --- | --- |
| Direct GraphQL over HTTP | Known endpoints, simple request/reply | Caller or gateway handles domain discovery and aggregation |
| GraphQL federation gateway | Unified graph with cross-service field resolution | Domain copies and domain aggregation still need modelling; evaluate existing gateway extensions first |
| GraphQL over Event Router | Existing router deployments needing dynamic providers, scoped domains and multiple independent replies | Custom discovery, security, compatibility and completion contracts; additional operational complexity |
| REST APIs | Resource-oriented services with established HTTP tooling | Same domain aggregation is possible, but clients do not automatically get GraphQL selection and type semantics |

HTTP can also perform parallel fan-out, service discovery and aggregation. Messaging does not automatically provide lower latency, durable delivery, exactly-once processing, resilience or better security. Establish the Event Router's actual delivery, ordering, domain, retry and availability guarantees before claiming any of these. Keep HTTP for the public boundary to retain standard GraphQL tooling.

## Initial proof of concept

The ecosystem implementation has now been located and its routing/discovery code reviewed. Next confirm its runtime guarantees and adapter integration points, then build two providers with the same approved customer schema, one UK and one US, and a separate gateway adapter. Support one read-only search operation, default caller-subtree scope with optional descendant narrowing, authenticated registration, expiring discovery leases, a frozen dispatch manifest, correlation, deadlines, duplicate suppression and per-domain outcomes.

Acceptance scenarios: commerce defaults to UK+US; US defaults to its descendants; US can narrow to Texas; parent and sibling scopes are rejected; narrowing excludes ancestor providers; UK-only returns one result; UK+US returns two domain entries; a US timeout preserves the UK result; duplicate replies are ignored; two UK replicas produce one UK result; incompatible schemas are rejected; unauthorised scopes are rejected; zero providers completes explicitly; an in-flight registration does not change its manifest. Reject mutations in this phase.

Compare this with the same gateway invoking the same providers over HTTP, including latency percentiles, throughput, timeout behaviour, deployment effort and operational complexity. Proceed only if the router simplifies an existing deployment or provides a demonstrated operational benefit. General federation, subscriptions, cross-domain writes and automatic global pagination are later decisions.

## Sources

- GraphQL serving over HTTP: https://graphql.org/learn/serving-over-http/
- GraphQL execution: https://graphql.org/learn/execution/
- GraphQL mutation semantics: https://graphql.org/learn/mutations/
- Apollo Federation: https://www.apollographql.com/docs/graphos/schema-design/federated-schemas/federation
- Apollo query plans: https://www.apollographql.com/docs/graphos/schema-design/federated-schemas/reference/query-plans

These sources describe GraphQL and federation. The Event Router design and proposed benefits above are engineering proposals, not capabilities established by those sources.

Implementation update: Domain is now shared from event-router-core; GraphQL query scope remains directional. String wire contracts and legacy branch matching are preserved.

## Implemented discovery layer

See capability-discovery.md for the current implementation. GraphQlCapabilities
carries schema metadata only; sender service ID/domain come from GlobalEvent.
The inspector, advertiser, discovery requester, leased registry, planner bridge
and in-memory wire example are implemented. Remote operation execution and reply
collection described above remain proposals, not delivered gateway behaviour.
