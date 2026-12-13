# GraphQL Domain Router Server

Provider-side capability advertising and GraphQlServer request handling. Applications
supply an executable GraphQL Java engine. Query parsing/argument validation and
resolvers run there; responses return through Event Router to the requester.
Mutations/subscriptions are rejected. Depends on core, without a client or HTTP
server dependency. See ../docs/query-execution.md.
