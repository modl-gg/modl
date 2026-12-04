package gg.modl.minecraft.core.cache;

import java.util.Objects;

public final class PlayerConnection {
    private final Object platformPlayer;

    private PlayerConnection(Object platformPlayer) {
        this.platformPlayer = Objects.requireNonNull(platformPlayer, "platformPlayer");
    }

    public static PlayerConnection of(Object platformPlayer) {
        return new PlayerConnection(platformPlayer);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PlayerConnection && ((PlayerConnection) other).platformPlayer == platformPlayer;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(platformPlayer);
    }
}
