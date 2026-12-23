package gg.modl.minecraft.api.http.response;

import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class PlayerJoinResponse {
    ActivePunishments activePunishments;
    PlayerNotifications pendingNotifications;
    @Nullable Long sessionStartedAt;

    public boolean isRefused() {
        return sessionStartedAt == null;
    }
}
