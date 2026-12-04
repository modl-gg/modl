package gg.modl.minecraft.core.player;

import gg.modl.minecraft.api.PlayerNames;
import org.jspecify.annotations.Nullable;

public final class PlayerName {
    private final String value;

    private PlayerName(String value) {
        this.value = value;
    }

    public static @Nullable PlayerName parse(String input) {
        return PlayerNames.isValid(input) ? new PlayerName(input) : null;
    }

    public String value() {
        return value;
    }

    @Override
    public String toString() {
        return value;
    }
}
