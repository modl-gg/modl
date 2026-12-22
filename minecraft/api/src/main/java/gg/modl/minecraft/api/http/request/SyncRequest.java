package gg.modl.minecraft.api.http.request;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.List;

@Value
public class SyncRequest {
    String lastSyncTimestamp;
    List<OnlinePlayer> onlinePlayers;
    @Nullable String serverName;
    @Nullable String serverInstanceId;

    @Value
    public static class OnlinePlayer {
        String uuid, username;
        @Nullable String ipAddress;
        long sessionDurationMs;
    }
}
