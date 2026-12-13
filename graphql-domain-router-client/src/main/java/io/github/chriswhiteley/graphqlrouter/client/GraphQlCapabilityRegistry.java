package io.github.chriswhiteley.graphqlrouter.client;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.graphqlrouter.Provider;
import io.github.chriswhiteley.graphqlrouter.QueryRoutingPlan;
import io.github.chriswhiteley.graphqlrouter.QueryRoutingPlanner;
import io.github.chriswhiteley.graphqlrouter.QueryScope;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlCapabilities;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Local leased registry populated only by remote capability announcements. */
public final class GraphQlCapabilityRegistry {
    private static final TypeReference<GraphQlCapabilities> PAYLOAD = new TypeReference<>() {};
    private final Domain localDomain;
    private final Clock clock;
    private final GraphQlSchemaInspector inspector;
    private final Predicate<GraphQlCapabilities> acceptedSchema;
    // Retain last-seen timestamps after expiry so replayed duplicates cannot renew a lease.
    private final ConcurrentHashMap<ServiceKey, Registration> registrations = new ConcurrentHashMap<>();

    public GraphQlCapabilityRegistry(Domain localDomain, Clock clock,
                                     GraphQlSchemaInspector inspector,
                                     Predicate<GraphQlCapabilities> acceptedSchema) {
        this.localDomain = Objects.requireNonNull(localDomain);
        this.clock = Objects.requireNonNull(clock);
        this.inspector = Objects.requireNonNull(inspector);
        this.acceptedSchema = Objects.requireNonNull(acceptedSchema);
    }

    @EventHandler(name = GraphQlEvents.CAPABILITIES_ADVERTISED, access = Access.GLOBAL)
    public void onCapabilities(GlobalEvent<GraphQlCapabilities> event) {
        if (event.getFromDomain() == null) {
            throw new IllegalArgumentException("GraphQL discovery requires fromDomain in the envelope");
        }
        var domain = new Domain(event.getFromDomain());
        var capabilities = Objects.requireNonNull(event.getSource(PAYLOAD), "capabilities");
        inspector.validate(capabilities);
        var key = new ServiceKey(event.getFromServiceId(), domain);
        var receivedAt = clock.millis();
        registrations.compute(key, (ignored, previous) -> {
            if (previous != null && previous.capabilities().advertisedAtEpochMillis()
                    >= capabilities.advertisedAtEpochMillis()) return previous;
            return new Registration(key, capabilities, Math.addExact(receivedAt, capabilities.leaseMillis()));
        });
    }

    public List<Registration> snapshot() {
        var now = clock.millis();
        return registrations.values().stream().filter(registration -> registration.expiresAtEpochMillis() > now
                        && acceptedSchema.test(registration.capabilities()))
                .sorted(Comparator.comparing((Registration registration) -> registration.service().domain().value())
                        .thenComparing(registration -> registration.service().serviceId())).toList();
    }

    public Optional<GraphQlCapabilities> capabilities(String serviceId, Domain domain) {
        var registration = registrations.get(new ServiceKey(serviceId, domain));
        return registration == null || registration.expiresAtEpochMillis() <= clock.millis()
                || !acceptedSchema.test(registration.capabilities())
                ? Optional.empty() : Optional.of(registration.capabilities());
    }

    public List<Provider> queryProviders() {
        return snapshot().stream().map(registration -> new Provider(registration.service().serviceId(),
                registration.service().domain(), registration.capabilities().schemaVersion(),
                registration.capabilities().queries())).toList();
    }

    public QueryRoutingPlan plan(QueryScope scope, String query, String version) {
        if (!scope.callerDomain().equals(localDomain)) {
            throw new IllegalArgumentException("Scope caller must match configured registry domain");
        }
        return new QueryRoutingPlanner().plan(scope, query, version, queryProviders());
    }

    /** Freeze one registry snapshot, then use the shared planner for all selected root fields. */
    public List<Registration> executionTargets(QueryScope scope, java.util.Set<String> fields, String version) {
        if (!scope.callerDomain().equals(localDomain))
            throw new IllegalArgumentException("Scope caller must match configured registry domain");
        var current = snapshot();
        var providers = current.stream().map(entry -> new Provider(entry.service().serviceId(), entry.service().domain(),
                entry.capabilities().schemaVersion(), entry.capabilities().queries())).toList();
        var plan = new QueryRoutingPlanner().plan(scope, fields, version, providers);
        var selected = plan.targets().stream().map(provider -> new ServiceKey(provider.serviceId(), provider.domain()))
                .collect(java.util.stream.Collectors.toSet());
        return current.stream().filter(entry -> selected.contains(entry.service())).toList();
    }

    public record ServiceKey(String serviceId, Domain domain) {
        public ServiceKey {
            if (Objects.requireNonNull(serviceId).isBlank()) throw new IllegalArgumentException("Blank serviceId");
            Objects.requireNonNull(domain);
        }
    }
    public record Registration(ServiceKey service, GraphQlCapabilities capabilities, long expiresAtEpochMillis) {}
}
