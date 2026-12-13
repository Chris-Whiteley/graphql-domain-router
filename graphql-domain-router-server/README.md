# GraphQL Domain Router Server

Provider-side capability advertising using the application's GraphQL schema.
Depends on core, without client or Micronaut dependencies. The advertiser is under
`io.github.chriswhiteley.graphqlrouter.server`. Remote request execution will be
introduced here next; advertising alone does not execute queries or mutations.

Build this module and prerequisites from the repository root:

```shell
./mvnw -pl graphql-domain-router-server -am verify
```
