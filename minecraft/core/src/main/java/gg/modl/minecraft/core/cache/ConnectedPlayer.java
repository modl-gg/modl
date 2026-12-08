package gg.modl.minecraft.core.cache;

import lombok.Value;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

@Value
public class ConnectedPlayer {
    UUID uuid;
    String username;
    @Nullable String ipAddress;
    PlayerConnection connection;
}
