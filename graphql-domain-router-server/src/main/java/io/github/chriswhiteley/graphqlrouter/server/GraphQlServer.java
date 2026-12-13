package io.github.chriswhiteley.graphqlrouter.server;

import com.fasterxml.jackson.core.type.TypeReference;
import graphql.ExecutionInput;
import graphql.GraphQL;
import graphql.language.OperationDefinition;
import io.github.chriswhiteley.eventrouter.*;
import io.github.chriswhiteley.graphqlrouter.contracts.GraphQlEvents;
import io.github.chriswhiteley.graphqlrouter.execution.*;
import io.github.chriswhiteley.graphqlrouter.schema.GraphQlSchemaInspector;
import java.time.Clock;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Server-side query adapter. GraphQL Java owns schema/argument validation and resolver execution. */
public final class GraphQlServer implements AutoCloseable {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(GraphQlServer.class);
    private static final TypeReference<ExecutionRequest> REQUEST = new TypeReference<>() {};
    private final Supplier<GraphQL> engine;
    private final EventDispatcher dispatcher;
    private final Clock clock;
    private final GraphQlSchemaInspector inspector;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore capacity = new Semaphore(64);
    private final AtomicBoolean closed = new AtomicBoolean();

    public GraphQlServer(Supplier<GraphQL> engine, EventDispatcher dispatcher, Clock clock, GraphQlSchemaInspector inspector) {
        this.engine = Objects.requireNonNull(engine);
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.clock = Objects.requireNonNull(clock);
        this.inspector = Objects.requireNonNull(inspector);
    }

    @EventHandler(name = GraphQlEvents.EXECUTION_REQUESTED, access = Access.GLOBAL)
    public void onRequest(GlobalEvent<ExecutionRequest> event) {
        var request = event.getSource(REQUEST);
        if (closed.get() || !capacity.tryAcquire()) {
            reply(event.getFromServiceId(), rejected(request, "SERVER_UNAVAILABLE", "Server is closed or busy"));
            return;
        }
        try {
            workers.execute(() -> {
                try {
                    LOG.info("Executing GraphQL request {}", request.requestId());
                    execute(request).whenComplete((result, failure) -> {
                        try {
                            reply(event.getFromServiceId(), failure == null ? result :
                                    new ExecutionReply(request.requestId(), ExecutionStatus.EXECUTION_FAILURE, null,
                                            "EXECUTION_FAILED", "GraphQL execution failed"));
                        } finally { capacity.release(); }
                    });
                } catch (RuntimeException failure) {
                    capacity.release();
                    reply(event.getFromServiceId(), new ExecutionReply(request.requestId(), ExecutionStatus.EXECUTION_FAILURE,
                            null, "EXECUTION_FAILED", "GraphQL execution failed"));
                }
            });
        } catch (RejectedExecutionException stopped) {
            capacity.release();
            reply(event.getFromServiceId(), rejected(request, "SERVER_CLOSED", "Server is closed"));
        }
    }

    private CompletableFuture<ExecutionReply> execute(ExecutionRequest request) {
        if (clock.millis() >= request.deadlineEpochMillis())
            return CompletableFuture.completedFuture(rejected(request, "DEADLINE_EXPIRED", "Request expired before execution"));
        // Never allow a mutation to bypass the read-only client API through raw messaging.
        try {
            if (GraphQlOperation.parse(request.operation()).type() != OperationDefinition.Operation.QUERY)
                return CompletableFuture.completedFuture(rejected(request, "UNSUPPORTED_OPERATION", "Only queries are enabled"));
        } catch (RuntimeException invalidDocument) {
            // Let the real engine produce the authoritative parse/validation response below.
        }
        var graphQL = Objects.requireNonNull(engine.get(), "GraphQL engine");
        var actual = inspector.inspect(graphQL.getGraphQLSchema(), "execution", 0, Duration.ofSeconds(90));
        if (!actual.schemaHash().equals(request.schemaHash()))
            return CompletableFuture.completedFuture(rejected(request, "SCHEMA_CHANGED", "Provider schema changed; refresh discovery"));
        var input = ExecutionInput.newExecutionInput().query(request.operation().document())
                .variables(request.operation().variables()).operationName(request.operation().operationName()).build();
        return graphQL.executeAsync(input).thenApply(result -> new ExecutionReply(request.requestId(),
                ExecutionStatus.COMPLETED, result.toSpecification(), null, null));
    }

    private ExecutionReply rejected(ExecutionRequest request, String code, String message) {
        return new ExecutionReply(request.requestId(), ExecutionStatus.REJECTED, null, code, message);
    }
    private void reply(String recipient, ExecutionReply result) {
        dispatcher.dispatchEvent(new Event<>(GraphQlEvents.EXECUTION_REPLIED, result, recipient));
    }
    @Override @EventHandler(name = "onShutdown")
    public void close() {
        if (closed.compareAndSet(false, true)) workers.shutdownNow();
    }
}
