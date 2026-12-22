package gg.modl.backend.realtime.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RealtimePropertiesTest {
    private static final long PLUGIN_INBOUND_LIVENESS_MILLIS = 75_000;
    private static final int HEARTBEATS_PER_PLUGIN_WINDOW = 3;

    @Test
    void theDefaultHeartbeatReachesThePluginThreeTimesBeforeItGivesUpOnTheConnection() {
        assertThat(new RealtimeProperties().getServerHeartbeatIntervalMs() * HEARTBEATS_PER_PLUGIN_WINDOW)
            .isLessThanOrEqualTo(PLUGIN_INBOUND_LIVENESS_MILLIS);
    }
}
