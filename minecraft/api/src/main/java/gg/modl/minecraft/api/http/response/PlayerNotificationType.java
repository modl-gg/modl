package gg.modl.minecraft.api.http.response;

import org.jspecify.annotations.Nullable;

public enum PlayerNotificationType {
    NOTICE,
    PLAYER_WARNING,
    MORE_WARNINGS,
    TICKET_REPLY,
    TICKET_CLOSED;

    public static PlayerNotificationType fromWire(@Nullable String wireType) {
        for (PlayerNotificationType type : values()) {
            if (type.name().equals(wireType)) return type;
        }
        return NOTICE;
    }
}
