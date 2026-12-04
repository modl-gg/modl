package gg.modl.backend.realtime.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.config.RealtimeWebSocketConfig;
import gg.modl.backend.realtime.state.RealtimeConnectionRegistry;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.state.RealtimeOutbox;
import gg.modl.backend.realtime.transport.RealtimeCodec;
import gg.modl.backend.realtime.transport.RealtimeSessionOperations;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.support.TestServers;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.web.socket.WebSocketSession;

class RealtimeServerHeartbeatEmitterWiringTest {

    @Test
    void springInjectsTheHeartbeatDeliveryExecutor() {
        List<Runnable> heartbeatTasks = new ArrayList<>();
        List<Runnable> otherTasks = new ArrayList<>();
        Executor heartbeatExecutor = heartbeatTasks::add;
        Executor otherExecutor = otherTasks::add;
        RealtimeConnectionRegistry registry = mock(RealtimeConnectionRegistry.class);
        RealtimeConnectionRegistry.RealtimeConnectionSnapshot connection = liveConnection();
        when(registry.snapshot()).thenReturn(List.of(connection));

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            RealtimeProperties properties = new RealtimeProperties();
            properties.setEnabled(true);
            context.registerBean(RealtimeProperties.class, () -> properties);
            context.registerBean(RealtimeConnectionRegistry.class, () -> registry);
            context.registerBean(RealtimeCodec.class, () -> mock(RealtimeCodec.class));
            context.registerBean(RealtimeSessionOperations.class, () -> mock(RealtimeSessionOperations.class));
            context.registerBean("otherExecutor", Executor.class, () -> otherExecutor);
            context.registerBean(RealtimeWebSocketConfig.HEARTBEAT_DELIVERY_EXECUTOR, Executor.class, () -> heartbeatExecutor);
            context.registerBean(RealtimeServerHeartbeatEmitter.class);
            context.refresh();

            RealtimeServerHeartbeatEmitter emitter = context.getBean(RealtimeServerHeartbeatEmitter.class);
            assertNotNull(emitter);
            emitter.emitHeartbeats();
        }

        assertEquals(1, heartbeatTasks.size());
        assertTrue(otherTasks.isEmpty());
    }

    private static RealtimeConnectionRegistry.RealtimeConnectionSnapshot liveConnection() {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.isOpen()).thenReturn(true);
        RealtimeConnectionState state = new RealtimeConnectionState(new RealtimeOutbox(16, 65_536), Clock.systemUTC());
        Server server = TestServers.server("server", "admin@example.com");
        server.setId("server-id");
        state.authenticate(RealtimePrincipal.minecraft(server));
        return new RealtimeConnectionRegistry.RealtimeConnectionSnapshot("live", session, state);
    }
}
