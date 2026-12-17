package gg.modl.minecraft.core.command;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

@FunctionalInterface
public interface ConnectedPlayers<P> {
    @Nullable P connected(UUID id);

    default boolean isConnected(P player, UUID claimedId) {
        return connected(claimedId) == player;
    }

    default @Nullable UUID idOf(P player, UUID claimedId) {
        return isConnected(player, claimedId) ? claimedId : null;
    }

    default CommandOrigin originOf(P player, UUID claimedId) {
        return isConnected(player, claimedId) ? CommandOrigin.player(claimedId) : CommandOrigin.unrecognized();
    }
}
