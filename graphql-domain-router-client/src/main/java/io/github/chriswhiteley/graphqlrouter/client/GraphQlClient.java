package io.github.chriswhiteley.graphqlrouter.client;

import com.fasterxml.jackson.core.type.TypeReference;
import graphql.language.OperationDefinition;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.graphqlrouter.QueryScope;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import io.github.chriswhiteley.graphqlrouter.execution.*;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Read-only request/reply API. Registers pending recipients before publishing any request. */
public final class GraphQlClient implements AutoCloseable {
    private static final TypeReference<ExecutionReply> REPLY = new TypeReference<>() {};
    private final GraphQlCapabilityRegistry registry;
    private final Domain configuredDomain;
    private final EventDispatcher dispatcher;
    private final Clock clock;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ConcurrentHashMap<String, Pending> requests = new ConcurrentHashMap<>();
    private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "graphql-query-deadlines"); thread.setDaemon(true); return thread;
    });

    public GraphQlClient(GraphQlCapabilityRegistry registry, Domain configuredDomain, EventDispatcher dispatcher, Clock clock) {
        this.registry = Objects.requireNonNull(registry);
        this.configuredDomain = Objects.requireNonNull(configuredDomain);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.clock = Objects.requireNonNull(clock);
    }

    public CompletableFuture<GraphQlExecutionResults> execute(GraphQlRequest operation, ExecutionOptions options) {
        try {
            Objects.requireNonNull(options);
            if (closed.get()) throw new IllegalStateException("GraphQL client is closed");
            var parsed = GraphQlOperation.parse(operation);
            if (parsed.type() != OperationDefinition.Operation.QUERY)
                throw new IllegalArgumentException("Only queries are enabled; mutations and subscriptions are not supported yet");
            var scope = QueryScope.resolve(configuredDomain, options.domain());
            var targets = registry.executionTargets(scope, parsed.rootFields(), options.schemaVersion());
            long deadline = Math.addExact(clock.millis(), options.timeout().toMillis());
            var requestId = UUID.randomUUID().toString();
            if (targets.isEmpty()) return CompletableFuture.completedFuture(new GraphQlExecutionResults(requestId, List.of(), "NO_PROVIDER"));
            var pending = new Pending(requestId, targets);
            requests.put(requestId, pending);
            // Close may race with registration; ensure a request cannot escape shutdown.
            if (closed.get()) {
                pending.finishMissing(ExecutionStatus.CLIENT_CLOSED, "CLIENT_CLOSED", "Client closed");
                return pending.future;
            }
            try {
                pending.setTimer(deadlines.schedule(() -> pending.finishMissing(ExecutionStatus.TIMEOUT,
                        "TIMEOUT", "No reply arrived before the deadline"), options.timeout().toMillis(), TimeUnit.MILLISECONDS));
            } catch (RejectedExecutionException stopped) {
                pending.finishMissing(ExecutionStatus.CLIENT_CLOSED, "CLIENT_CLOSED", "Client closed");
                return pending.future;
            }
            pending.future.whenComplete((result, failure) -> {
                if (pending.future.isCancelled()) pending.finishMissing(ExecutionStatus.REJECTED, "CANCELLED", "Caller cancelled");
            });
            for (var target : targets) {
                if (pending.isDone()) break;
                var payload = new ExecutionRequest(requestId, operation, target.capabilities().schemaHash(), deadline);
                try {
                    var event = new Event<>(GraphQlEvents.EXECUTION_REQUESTED, payload, target.service().serviceId());
                    var note = dispatcher.dispatchEvent(event);
                    if (!note.getRemoteServices().contains(target.service().serviceId())) {
                        pending.accept(target.service(), new ExecutionReply(requestId, ExecutionStatus.UNAVAILABLE, null,
                                "NO_ROUTE", "Provider is not currently routable"));
                    }
                } catch (RuntimeException failure) {
                    pending.accept(target.service(), new ExecutionReply(requestId, ExecutionStatus.UNAVAILABLE, null,
                            "DISPATCH_FAILED", "Request dispatch failed"));
                }
            }
            return pending.future;
        } catch (RuntimeException invalid) {
            return CompletableFuture.failedFuture(invalid);
        }
    }

    @EventHandler(name = GraphQlEvents.EXECUTION_REPLIED, access = Access.GLOBAL)
    public void onReply(GlobalEvent<ExecutionReply> event) {
        if (event.getFromDomain() == null) return;
        var reply = event.getSource(REPLY);
        var pending = requests.get(reply.requestId());
        if (pending != null) pending.accept(new GraphQlCapabilityRegistry.ServiceKey(event.getFromServiceId(),
                new Domain(event.getFromDomain())), reply);
    }

    public int pendingRequestCount() { return requests.size(); }
    @Override @EventHandler(name = "onShutdown")
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        requests.values().forEach(pending -> pending.finishMissing(ExecutionStatus.CLIENT_CLOSED, "CLIENT_CLOSED", "Client closed"));
        deadlines.shutdownNow();
    }

    private final class Pending {
        final String id;
        final List<GraphQlCapabilityRegistry.Registration> targets;
        final Set<GraphQlCapabilityRegistry.ServiceKey> expected;
        final Map<GraphQlCapabilityRegistry.ServiceKey, ProviderExecutionResult> outcomes = new HashMap<>();
        final CompletableFuture<GraphQlExecutionResults> future = new CompletableFuture<>();
        ScheduledFuture<?> timer;
        boolean done;
        Pending(String id, List<GraphQlCapabilityRegistry.Registration> targets) {
            this.id = id; this.targets = List.copyOf(targets);
            expected = targets.stream().map(GraphQlCapabilityRegistry.Registration::service)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
        synchronized boolean isDone() { return done; }
        synchronized void setTimer(ScheduledFuture<?> timer) {
            if (done) timer.cancel(false); else this.timer = timer;
        }
        void accept(GraphQlCapabilityRegistry.ServiceKey key, ExecutionReply reply) {
            GraphQlExecutionResults complete = null;
            synchronized (this) {
                if (done || !expected.contains(key) || outcomes.containsKey(key)) return;
                outcomes.put(key, new ProviderExecutionResult(key.serviceId(), key.domain().value(), reply.status(),
                        reply.response(), reply.failureCode(), reply.failureMessage()));
                if (outcomes.size() == expected.size()) complete = snapshot();
            }
            if (complete != null) finish(complete);
        }
        void finishMissing(ExecutionStatus status, String code, String message) {
            GraphQlExecutionResults complete;
            synchronized (this) {
                if (done) return;
                for (var key : expected) outcomes.putIfAbsent(key, new ProviderExecutionResult(key.serviceId(),
                        key.domain().value(), status, null, code, message));
                complete = snapshot();
            }
            finish(complete);
        }
        private GraphQlExecutionResults snapshot() {
            done = true;
            if (timer != null) timer.cancel(false);
            return new GraphQlExecutionResults(id, targets.stream().map(target -> outcomes.get(target.service())).toList(), null);
        }
        private void finish(GraphQlExecutionResults result) {
            requests.remove(id, this);
            future.complete(result); // Never invoke application callbacks while holding this monitor.
        }
    }
}
