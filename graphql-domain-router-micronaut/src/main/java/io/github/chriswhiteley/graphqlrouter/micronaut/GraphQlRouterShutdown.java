package io.github.chriswhiteley.graphqlrouter.micronaut;
import io.github.chriswhiteley.eventrouter.EventDispatcher;
import io.github.chriswhiteley.eventrouter.NamedEvent;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.event.ShutdownEvent;
import io.micronaut.runtime.event.annotation.EventListener;
import jakarta.inject.Singleton;
/** Notify router-managed handlers as well as closing DI-managed GraphQL resources. */
@Singleton @Requires(property = "graphql-domain-router.enabled", value = "true")
public class GraphQlRouterShutdown {
    private final EventDispatcher dispatcher;
    public GraphQlRouterShutdown(EventDispatcher dispatcher) { this.dispatcher = dispatcher; }
    @EventListener public void onShutdown(ShutdownEvent event) {
        dispatcher.dispatchEvent(new NamedEvent("onShutdown"));
    }
}
