# GraphQL Domain Router Micronaut

Opt-in application factory and lifecycle wiring for GraphQL clients and providers.
Enable graphql-domain-router.enabled; enable client.enabled for the client role,
and supply a GraphQL engine bean for the provider role. No HTTP server dependency
is required. Also retains the manual discovery assembly and in-memory example.
Start with the [developer guide](../docs/developer-guide.md). See
[query execution](../docs/query-execution.md) for protocol details and the
[Kafka playground](https://github.com/Chris-Whiteley/event-router-playgrounds/tree/main/graphql-kafka-micronaut)
for runnable applications.
