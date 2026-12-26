package gg.modl.minecraft.features.config;

import java.util.Locale;
import java.util.Optional;

public enum HotbarAction {
    TARGET_SELECTOR,
    VANISH_TOGGLE,
    STAFF_MENU,
    RANDOM_TELEPORT,
    FREEZE_TARGET,
    STOP_TARGET,
    INSPECT_TARGET,
    OPEN_INVENTORY,
    TELEPORT_TO_TARGET,
    HACKREPORT_TARGET;

    static Optional<HotbarAction> parse(String name) {
        for (HotbarAction action : values()) {
            if (action.configName().equals(name)) return Optional.of(action);
        }
        return Optional.empty();
    }

    public String configName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
