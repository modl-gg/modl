package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import gg.modl.minecraft.api.AbstractPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.GameProfileCache;
import org.jspecify.annotations.Nullable;

import java.net.SocketAddress;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public final class Profiles {
    private static final String TEXTURES = "textures";

    private Profiles() {
    }

    public static UUID id(GameProfile profile) {
        return profile.getId();
    }

    public static String name(GameProfile profile) {
        return profile.getName();
    }

    public static @Nullable String textures(GameProfile profile) {
        Collection<Property> textures = profile.getProperties().get(TEXTURES);
        return textures.isEmpty() ? null : PropertyValues.of(textures.iterator().next());
    }

    public static @Nullable Component vanillaRefusal(MinecraftServer server, SocketAddress address, GameProfile profile) {
        return server.getPlayerList().canPlayerLogin(address, profile);
    }

    public static @Nullable AbstractPlayer known(@Nullable MinecraftServer server, UUID uuid) {
        GameProfileCache cache = server == null ? null : server.getProfileCache();
        return cache == null ? null : offline(cache.get(uuid));
    }

    public static @Nullable AbstractPlayer known(@Nullable MinecraftServer server, String name) {
        GameProfileCache cache = server == null ? null : server.getProfileCache();
        return cache == null ? null : offline(cache.get(name));
    }

    private static @Nullable AbstractPlayer offline(Optional<GameProfile> profile) {
        return profile.map(found -> new AbstractPlayer(found.getId(), found.getName(), false)).orElse(null);
    }
}
