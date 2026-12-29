package gg.modl.minecraft.modded.adapter.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public final class Ids {
    private Ids() {
    }

    public static @Nullable Identifier parse(String id) {
        return Identifier.tryParse(id);
    }

    public static String levelId(Level level) {
        return level.dimension().identifier().toString();
    }

    public static @Nullable ServerLevel findLevel(@Nullable MinecraftServer server, String levelId) {
        if (server == null) return null;
        for (ServerLevel level : server.getAllLevels()) {
            if (levelId(level).equals(levelId)) return level;
        }
        return null;
    }

    public static ServerLevel levelOf(ServerPlayer player) {
        return player.level();
    }

    public static Optional<Item> item(String id) {
        Identifier location = parse(id);
        return location == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(location);
    }
}
