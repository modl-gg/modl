package gg.modl.minecraft.modded.adapter.player;

import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

public final class PlayerDepartures {
    private static volatile @Nullable Consumer<ServerPlayer> listener;

    private PlayerDepartures() {
    }

    public static void listen(Consumer<ServerPlayer> departures) {
        listener = departures;
    }

    public static void left(ServerPlayer player) {
        Consumer<ServerPlayer> current = listener;
        if (current != null) current.accept(player);
    }
}
