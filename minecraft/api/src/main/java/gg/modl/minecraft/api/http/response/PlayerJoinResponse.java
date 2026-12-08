package gg.modl.minecraft.api.http.response;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

@Value
public class PlayerJoinResponse {
    ActivePunishments activePunishments;
    List<Map<String, Object>> pendingNotifications;
    @Nullable Long sessionStartedAt;

    public boolean isRefused() {
        return sessionStartedAt == null;
    }
}
