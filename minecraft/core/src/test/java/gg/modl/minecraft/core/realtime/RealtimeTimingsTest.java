package gg.modl.minecraft.core.realtime;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RealtimeTimingsTest {
    @Test
    void aServerWaitsThirtySecondsForTheHandshakeAndReconnectsAfterOne() {
        assertEquals(TimeUnit.SECONDS.toMillis(30), RealtimeTimings.STANDARD.getHandshakeTimeoutMillis());
        assertEquals(TimeUnit.SECONDS.toMillis(1), RealtimeTimings.STANDARD.getInitialReconnectDelayMillis());
    }
}
