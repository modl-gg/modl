package gg.modl.minecraft.api.http.request;

import lombok.AllArgsConstructor;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;

@Value
@AllArgsConstructor
public class StartupRequest {
    String pluginVersion;
    String platformType;
    String serverVersion;
    int maxPlayers;
    @With ServerRole serverRole;
    @With @Nullable String serverInstanceId;

    public StartupRequest(String pluginVersion, String platformType, String serverVersion, int maxPlayers) {
        this(pluginVersion, platformType, serverVersion, maxPlayers, ServerRole.CORE, null);
    }

    public enum ServerRole {
        CORE,
        MEMBER
    }
}
