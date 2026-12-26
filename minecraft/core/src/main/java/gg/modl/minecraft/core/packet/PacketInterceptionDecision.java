package gg.modl.minecraft.core.packet;

import gg.modl.minecraft.core.util.PluginLogger;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Value;

@Value
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PacketInterceptionDecision {
    boolean enabled;
    String reason;
    @Getter(AccessLevel.NONE) Notice notice;

    static PacketInterceptionDecision enabled(String reason) {
        return new PacketInterceptionDecision(true, reason, Notice.DEBUG);
    }

    static PacketInterceptionDecision overridden(String reason) {
        return new PacketInterceptionDecision(true, reason, Notice.WARNING);
    }

    static PacketInterceptionDecision disabled(String reason) {
        return new PacketInterceptionDecision(false, reason, Notice.WARNING);
    }

    static PacketInterceptionDecision unavailable(String reason) {
        return new PacketInterceptionDecision(false, reason, Notice.INFO);
    }

    public void report(PluginLogger logger) {
        notice.log(logger, "modl packet interception is " + (enabled ? "on: " : "off: ") + reason);
    }

    private enum Notice {
        DEBUG {
            @Override
            void log(PluginLogger logger, String message) {
                logger.debug(message);
            }
        },
        INFO {
            @Override
            void log(PluginLogger logger, String message) {
                logger.info(message);
            }
        },
        WARNING {
            @Override
            void log(PluginLogger logger, String message) {
                logger.warning(message);
            }
        };

        abstract void log(PluginLogger logger, String message);
    }
}
