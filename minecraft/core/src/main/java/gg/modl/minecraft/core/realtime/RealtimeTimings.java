package gg.modl.minecraft.core.realtime;

import lombok.Value;

@Value
class RealtimeTimings {
    static final RealtimeTimings STANDARD = new RealtimeTimings(30_000, 1_000);

    long handshakeTimeoutMillis;
    long initialReconnectDelayMillis;
}
