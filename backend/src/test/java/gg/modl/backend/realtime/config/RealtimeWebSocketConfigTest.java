package gg.modl.backend.realtime.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import gg.modl.backend.realtime.transport.RealtimeWebSocketHandler;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

class RealtimeWebSocketConfigTest {

    @Test
    void containerLimitsMatchRealtimeProperties() {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setMaxFrameBytes(32_768);
        properties.setMaxTextFrameBytes(512);
        properties.setIdleTimeoutMs(70_000);
        properties.setAsyncSendTimeoutMs(8_000);
        RealtimeWebSocketConfig config = new RealtimeWebSocketConfig(
            mock(RealtimeWebSocketHandler.class),
            mock(RealtimeConnectionLimitHandshakeInterceptor.class),
            new RealtimeRequestOriginInterceptor(),
            properties
        );

        ServletServerContainerFactoryBean container = config.realtimeWebSocketContainer();

        assertEquals(32_768, container.getMaxBinaryMessageBufferSize());
        assertEquals(512, container.getMaxTextMessageBufferSize());
        assertEquals(70_000, container.getMaxSessionIdleTimeout());
        assertEquals(8_000, container.getAsyncSendTimeout());
    }

    @Test
    void heartbeatDeliveryRunsOnVirtualThreads() throws Exception {
        RealtimeWebSocketConfig config = new RealtimeWebSocketConfig(
            mock(RealtimeWebSocketHandler.class),
            mock(RealtimeConnectionLimitHandshakeInterceptor.class),
            new RealtimeRequestOriginInterceptor(),
            new RealtimeProperties()
        );
        ExecutorService executor = config.realtimeHeartbeatDeliveryExecutor();
        try {
            assertTrue(executor.submit(() -> Thread.currentThread().isVirtual()).get(5, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }
}
