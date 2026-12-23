package gg.modl.backend.player.dto.response;

import gg.modl.backend.player.data.punishment.MuteChannels;
import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public record PunishmentStanding(boolean active, @Nullable Instant expires, boolean appealable, MuteChannels channels) {
    private static final String ACTIVE_KEY = "active";
    private static final String EXPIRES_KEY = "expires";
    private static final String APPEALABLE_KEY = "isAppealable";

    public PunishmentStanding(boolean active, @Nullable Instant expires, boolean appealable) {
        this(active, expires, appealable, MuteChannels.NONE);
    }

    public Map<String, Object> releasedDataOver(Map<String, Object> stored) {
        Map<String, Object> released = new LinkedHashMap<>(stored);
        released.put(ACTIVE_KEY, active);
        released.put(APPEALABLE_KEY, appealable);
        released.remove(EXPIRES_KEY);
        if (expires != null) {
            released.put(EXPIRES_KEY, expires.toEpochMilli());
        }
        return released;
    }
}
