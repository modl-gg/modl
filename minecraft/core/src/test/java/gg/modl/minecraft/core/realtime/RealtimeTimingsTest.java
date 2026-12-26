package gg.modl.minecraft.core.realtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RealtimeTimingsTest {
    @Test
    void aServerTakesTheConnectionForDeadAfterThreeMissedHeartbeats() {
        assertEquals(75_000, RealtimeConnection.INBOUND_LIVENESS_TIMEOUT_MILLIS);
    }
}
