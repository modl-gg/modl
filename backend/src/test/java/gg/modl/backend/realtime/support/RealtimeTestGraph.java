package gg.modl.backend.realtime.support;

import gg.modl.backend.network.NetworkHub;
import gg.modl.backend.realtime.auth.RealtimeAuthenticator;
import gg.modl.backend.realtime.auth.RealtimeTopicAuthorizer;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionCleanup;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.metrics.RealtimeMetrics;
import gg.modl.backend.realtime.rate.PluginInboundBudget;
import gg.modl.backend.realtime.rate.RealtimeMessageRateLimiter;
import gg.modl.backend.realtime.rate.RealtimeUnauthenticatedConnectionLimiter;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeOutboundExecutor;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.realtime.transport.RealtimeWebSocketHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.util.function.Consumer;

public final class RealtimeTestGraph {
    private final RealtimeProperties properties;
    private final RealtimeConnectionRegistry registry;
    private final RealtimeMessageRateLimiter rateLimiter;
    private final RealtimeUnauthenticatedConnectionLimiter connectionLimiter;
    private final PluginInboundBudget pluginBudget;
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final RealtimeMetrics metrics = new RealtimeMetrics(meters);
    private final RealtimeConnectionCleanup cleanup;
    private final RealtimeSessionOperations operations;

    private RealtimeTestGraph(RealtimeProperties properties, Clock clock, RealtimeOutboundExecutor outbound,
                              Consumer<RealtimeConnectionClosedEvent> closed) {
        this.properties = properties;
        this.registry = new RealtimeConnectionRegistry(properties, clock);
        this.rateLimiter = new RealtimeMessageRateLimiter(properties, clock);
        this.connectionLimiter = new RealtimeUnauthenticatedConnectionLimiter(properties, clock);
        this.pluginBudget = new PluginInboundBudget(clock);
        this.cleanup = new RealtimeConnectionCleanup(registry, rateLimiter, pluginBudget, connectionLimiter, metrics, event -> {
            if (event instanceof RealtimeConnectionClosedEvent closedEvent) {
                closed.accept(closedEvent);
            }
        });
        this.operations = new RealtimeSessionOperations(registry, cleanup, metrics, outbound);
    }

    public static RealtimeTestGraph create(RealtimeProperties properties, Clock clock) {
        return create(properties, clock, new RealtimeOutboundExecutor(Runnable::run, Runnable::run));
    }

    public static RealtimeTestGraph create(RealtimeProperties properties, Clock clock, RealtimeOutboundExecutor outbound) {
        return create(properties, clock, outbound, event -> { });
    }

    public static RealtimeTestGraph create(RealtimeProperties properties, Clock clock, RealtimeOutboundExecutor outbound,
                                           Consumer<RealtimeConnectionClosedEvent> closed) {
        return new RealtimeTestGraph(properties, clock, outbound, closed);
    }

    public RealtimeConnectionRegistry registry() {
        return registry;
    }

    public RealtimeMessageRateLimiter rateLimiter() {
        return rateLimiter;
    }

    public RealtimeUnauthenticatedConnectionLimiter connectionLimiter() {
        return connectionLimiter;
    }

    public PluginInboundBudget pluginBudget() {
        return pluginBudget;
    }

    public SimpleMeterRegistry meters() {
        return meters;
    }

    public RealtimeMetrics metrics() {
        return metrics;
    }

    public RealtimeConnectionCleanup cleanup() {
        return cleanup;
    }

    public RealtimeSessionOperations operations() {
        return operations;
    }

    public RealtimeWebSocketHandler handler(RealtimeCodec codec, RealtimeAuthenticator authenticator, RealtimeTopicAuthorizer topics,
                                            NetworkHub hub) {
        return new RealtimeWebSocketHandler(properties, codec, authenticator, topics, registry, rateLimiter, cleanup, metrics,
            operations, connectionLimiter, pluginBudget, hub);
    }
}
