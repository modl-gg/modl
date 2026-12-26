package gg.modl.minecraft.replay.recording;

import gg.modl.minecraft.replay.format.ReplayLimits;
import lombok.Builder;
import lombok.Value;

@Value
@Builder(toBuilder = true)
class ReplayBounds {
    static final int MAX_PARTIAL_SECTIONS = 512;
    static final ReplayBounds UPLOAD = ReplayBounds.builder()
            .compressedBytes(ReplayLimits.MAX_COMPRESSED_BYTES)
            .uncompressedBytes(ReplayLimits.MAX_UNCOMPRESSED_BYTES)
            .sections(ReplayLimits.MAX_SECTIONS)
            .events(ReplayLimits.MAX_EVENTS)
            .keyframes(ReplayLimits.MAX_KEYFRAMES)
            .snapshotEntries(ReplayLimits.MAX_SNAPSHOT_ENTRIES)
            .blockStates(ReplayLimits.MAX_BLOCK_STATES)
            .strings(ReplayLimits.MAX_STRINGS)
            .blockEntities(ReplayLimits.MAX_BLOCK_ENTITIES)
            .worldBytes(ReplayLimits.MAX_WORLD_BYTES)
            .partialSections(MAX_PARTIAL_SECTIONS)
            .build();

    long compressedBytes;
    long uncompressedBytes;
    int sections;
    long events;
    int keyframes;
    int snapshotEntries;
    int blockStates;
    int strings;
    int blockEntities;
    long worldBytes;
    int partialSections;
}
