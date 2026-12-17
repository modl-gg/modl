package gg.modl.minecraft.core;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.cache.ConnectedPlayer;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.text.ChatText;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.UUID;

public interface PlatformPlayers extends PlayerLookup {
    @Nullable CirrusPlayerWrapper getPlayerWrapper(UUID uuid);
    int getMaxPlayers();
    Collection<ConnectedPlayer> getConnectedPlayers();
    void kickPlayer(AbstractPlayer player, String reason);
    void kick(PlayerConnection connection, String reason);

    default void kickPlayer(AbstractPlayer player, ChatText reason) {
        kickPlayer(player, reason.legacyText());
    }

    default void kick(PlayerConnection connection, ChatText reason) {
        kick(connection, reason.legacyText());
    }

    default @Nullable String getPlayerSkinTexture(UUID uuid) { return null; }

    default boolean areMenusAvailable() { return true; }
}
