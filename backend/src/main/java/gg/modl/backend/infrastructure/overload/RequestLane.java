package gg.modl.backend.infrastructure.overload;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RequestLane {
    LOGIN(128, 128, 100),
    PLUGIN(256, 256, 75),
    PANEL(128, 32, 50),
    SIGN_IN(24, 4, 5),
    REALTIME(32, 8, 0),
    PUBLIC(48, 8, 20),
    STATIC(40, 8, 0),
    TRANSFER(40, 8, 0),
    PLUGIN_UPLOAD(24, 6, 0);

    private final int slots;
    private final int slotsPerNetwork;
    private final int memoryPercent;

    boolean neverRunsOutOfMemoryBudget() {
        return this == LOGIN;
    }

    boolean hasCheckedKey() {
        return this == LOGIN || this == PLUGIN;
    }

    boolean waitsForMemory() {
        return this == PANEL || this == PLUGIN;
    }

    boolean streams() {
        return this == REALTIME || this == STATIC || this == TRANSFER || this == PLUGIN_UPLOAD;
    }
}
