package gg.modl.minecraft.api.http.response;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.List;

@Value
public class PlayerJoinResponse {
    ActivePunishments activePunishments;
    List<SyncResponse.PlayerNotification> pendingNotifications;
    @Nullable Long sessionStartedAt;
    @Nullable Long firstSeenAt;

    public boolean isRefused() {
        return sessionStartedAt == null;
    }
}
