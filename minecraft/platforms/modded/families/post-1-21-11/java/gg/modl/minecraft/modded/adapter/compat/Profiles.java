package gg.modl.minecraft.modded.adapter.compat;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import gg.modl.minecraft.api.AbstractPlayer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;
import org.jspecify.annotations.Nullable;

import java.net.SocketAddress;
import java.util.Collection;
import java.util.UUID;

public final class Profiles {
    private static final String TEXTURES = "textures";

    private Profiles() {
    }

    public static UUID id(GameProfile profile) {
        return profile.id();
    }

    public static String name(GameProfile profile) {
        return profile.name();
    }

    public static @Nullable String textures(GameProfile profile) {
        Collection<Property> textures = profile.properties().get(TEXTURES);
        return textures.isEmpty() ? null : textures.iterator().next().value();
    }

    public static @Nullable Component vanillaRefusal(MinecraftServer server, SocketAddress address, GameProfile profile) {
        return server.getPlayerList().canPlayerLogin(address, new NameAndId(profile));
    }

    public static @Nullable AbstractPlayer knownOffline(@Nullable MinecraftServer server, String name) {
        if (server == null) return null;
        return server.services().nameToIdCache().get(UUIDUtil.createOfflinePlayerUUID(name))
                .map(found -> new AbstractPlayer(found.id(), found.name(), false)).orElse(null);
    }
}
