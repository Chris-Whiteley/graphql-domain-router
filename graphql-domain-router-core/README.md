# GraphQL Domain Router Core

Shared capability contracts, schema inspection, scope validation, provider metadata
and recipient planning. The execution package adds immutable request/reply contracts,
provider outcomes and GraphQL operation/fragment inspection. Applications should normally use the client or server
artifact, which brings core transitively. The internal lifecycle helper is shared
implementation infrastructure, not a supported application-facing API.

Build this module and prerequisites from the repository root:

```shell
./mvnw -pl graphql-domain-router-core -am verify
```
