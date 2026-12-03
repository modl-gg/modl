package gg.modl.minecraft.api.anticheat;

import java.util.UUID;

public interface RegisteredAnticheat {
    String name();

    void flag(UUID player, String playerName, String check, String details);

    void unregister();
}
