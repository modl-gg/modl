package gg.modl.minecraft.api.http.request;

import lombok.Value;
import org.jspecify.annotations.Nullable;

@Value
public class PlayerLoginRequest {
    String minecraftUuid;
    String username;
    @Nullable String ipAddress;
    @Nullable String skinHash, serverName;
}
