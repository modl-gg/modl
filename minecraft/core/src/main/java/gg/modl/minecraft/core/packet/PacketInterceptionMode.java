package gg.modl.minecraft.core.packet;

import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

public enum PacketInterceptionMode {
    AUTO,
    ENABLED,
    DISABLED;

    public static PacketInterceptionMode fromConfig(@Nullable Object value, PluginLogger logger) {
        if (value == null) return AUTO;
        if (value instanceof Boolean) return (Boolean) value ? ENABLED : DISABLED;
        String normalized = String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        for (PacketInterceptionMode mode : values()) {
            if (mode.name().equals(normalized)) return mode;
        }
        logger.warning(PacketInterceptionPolicy.CONFIG_KEY
                + " in config.yml must be auto, enabled, or disabled; using auto.");
        return AUTO;
    }
}
