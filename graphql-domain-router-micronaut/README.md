# GraphQL Domain Router Micronaut

Adapter/assembly module depending on client, server and Event Router Micronaut.
Contains the existing GraphQlDiscoveryComponents assembly helper, in-memory example
and cross-module integration tests. It does not yet provide an automatic Micronaut
factory. Expose the assembly's individual component beans as described in the
repository's capability-discovery guide.

Build this module and prerequisites from the repository root:

```shell
./mvnw -pl graphql-domain-router-micronaut -am verify
```
