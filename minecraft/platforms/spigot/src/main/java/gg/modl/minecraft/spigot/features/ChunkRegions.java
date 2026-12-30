package gg.modl.minecraft.spigot.features;

import gg.modl.minecraft.core.util.PublicMethods;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.lang.reflect.Method;
import java.util.Optional;

final class ChunkRegions {
    private final Optional<Method> ownership;

    private ChunkRegions(Optional<Method> ownership) {
        this.ownership = ownership;
    }

    static ChunkRegions ofServer() {
        return of(Bukkit.class);
    }

    static ChunkRegions of(Class<?> server) {
        return new ChunkRegions(PublicMethods.staticWithParameters(server, "isOwnedByCurrentRegion", World.class, int.class, int.class));
    }

    boolean ownsHere(World world, int chunkX, int chunkZ) {
        if (!ownership.isPresent()) return true;
        try {
            return !Boolean.FALSE.equals(ownership.get().invoke(null, world, chunkX, chunkZ));
        } catch (ReflectiveOperationException unavailable) {
            return true;
        }
    }
}
