package gg.modl.minecraft.spigot.features;

import lombok.Value;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class UnrecordedChunks {
    private final UUID world;
    private final Set<Position> positions = ConcurrentHashMap.newKeySet();
    private volatile int nextRing;
    private @Nullable Position servedCenter;
    private int servedRadius;

    UnrecordedChunks(World world, Position center, int viewChunks) {
        this.world = world.getUID();
        positions.addAll(center.square(viewChunks));
    }

    boolean in(World other) {
        return world.equals(other.getUID());
    }

    boolean isEmpty() {
        return positions.isEmpty();
    }

    void remove(Position position) {
        positions.remove(position);
    }

    void dropBeyond(Position center, int viewChunks) {
        positions.removeIf(position -> position.distance(center) > viewChunks);
    }

    List<Position> around(Position center, int radiusChunks) {
        List<Position> around = center.square(radiusChunks);
        around.retainAll(positions);
        around.sort(Comparator.comparingInt(position -> position.squaredDistance(center)));
        return around;
    }

    int nextRing() {
        return nextRing;
    }

    void reachRing(int ring) {
        nextRing = Math.max(nextRing, ring);
    }

    boolean servedAround(Position center, int radiusChunks) {
        Position served = servedCenter;
        return served != null && served.equals(center) && radiusChunks == servedRadius;
    }

    void markServed(Position center, int radiusChunks) {
        servedCenter = center;
        servedRadius = radiusChunks;
    }

    @Value
    static class Position {
        int x;
        int z;

        static Position of(Player player) {
            Location location = player.getLocation();
            return new Position(location.getBlockX() >> 4, location.getBlockZ() >> 4);
        }

        int distance(Position other) {
            return Math.max(Math.abs(x - other.x), Math.abs(z - other.z));
        }

        private int squaredDistance(Position other) {
            int dx = x - other.x;
            int dz = z - other.z;
            return dx * dx + dz * dz;
        }

        private List<Position> square(int radius) {
            List<Position> square = new ArrayList<>((2 * radius + 1) * (2 * radius + 1));
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) square.add(new Position(x + dx, z + dz));
            }
            return square;
        }
    }
}
