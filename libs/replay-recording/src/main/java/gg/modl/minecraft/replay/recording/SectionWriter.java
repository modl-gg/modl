package gg.modl.minecraft.replay.recording;

import com.google.protobuf.ByteString;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayWorldSection;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

final class SectionWriter {
    private final List<IncludedChunk> included = new ArrayList<>();
    private final ColumnHistory history;
    private final BiomeNames biomes;
    private final Logger logger;
    private final Set<Long> written = new HashSet<>();
    private long sectionCount;

    SectionWriter(Map<Long, StoredChunk> chunks, Map<Integer, WorldSegment> segments, PathTracker path, ColumnHistory history,
                  BiomeNames biomes, int radiusBlocks, Logger logger) {
        this.history = history;
        this.biomes = biomes;
        this.logger = logger;
        int radiusChunks = RadiusChunks.of(radiusBlocks);
        for (Map.Entry<Long, StoredChunk> entry : chunks.entrySet()) {
            long key = entry.getKey();
            WorldSegment segment = segments.get(BlockPositions.chunkSegment(key));
            if (segment == null || !path.includes(key, radiusChunks)) continue;
            included.add(new IncludedChunk(key, entry.getValue(), segment));
            history.schedule(key, segment, entry.getValue());
        }
    }

    void write(BoundedReplayWriter writer, FileTables tables) throws IOException {
        for (IncludedChunk chunk : included) {
            WorldSegment segment = chunk.segment;
            DecodedColumn column = open(chunk);
            history.requireWithin(writer.bounds());
            if (column == null) continue;
            written.add(chunk.key);
            for (DecodedSection section : column.sections()) {
                if (section.isEmpty()) continue;
                ReplayFrame frame = ReplayFrame.newBuilder().setSection(section(segment.getId(), column, section, tables)).build();
                tables.flush(writer);
                writer.write(frame);
                sectionCount++;
            }
        }
    }

    boolean wrote(int segment, int x, int z) {
        return segment >= 0 && written.contains(BlockPositions.chunkKey(segment, x >> 4, z >> 4));
    }

    long sectionCount() {
        return sectionCount;
    }

    private @Nullable DecodedColumn open(IncludedChunk chunk) {
        try {
            return history.opening(chunk.key, chunk.chunk, chunk.segment);
        } catch (Exception e) {
            logger.log(Level.FINE, "[replay] Skipping a stored chunk that cannot be decoded", e);
            return null;
        }
    }

    private ReplayWorldSection section(int world, DecodedColumn column, DecodedSection section, FileTables tables) {
        ReplayWorldSection.Builder builder = ReplayWorldSection.newBuilder()
                .setWorld(world)
                .setX(column.chunkX())
                .setY(section.getSectionY())
                .setZ(column.chunkZ());
        int[] states = section.getStates();
        if (states != null && !section.isAir()) {
            for (int state : states) builder.addStates(tables.block(state));
        }
        byte[] sky = section.getSkyLight();
        if (sky != null) builder.setSkyLight(ByteString.copyFrom(sky));
        byte[] block = section.getBlockLight();
        if (block != null) builder.setBlockLight(ByteString.copyFrom(block));
        int[] biomeIds = section.getBiomes();
        if (biomeIds != null) {
            for (int biome : biomeIds) builder.addBiomes(tables.literal(biomes.name(biome)));
        }
        return builder.build();
    }

    private static final class IncludedChunk {
        private final long key;
        private final StoredChunk chunk;
        private final WorldSegment segment;

        private IncludedChunk(long key, StoredChunk chunk, WorldSegment segment) {
            this.key = key;
            this.chunk = chunk;
            this.segment = segment;
        }
    }
}
