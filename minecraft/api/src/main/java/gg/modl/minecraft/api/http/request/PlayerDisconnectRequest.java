package gg.modl.minecraft.api.http.request;

import lombok.Value;

@Value
public class PlayerDisconnectRequest {
    String minecraftUuid;
    long sessionStartedAt;
}
