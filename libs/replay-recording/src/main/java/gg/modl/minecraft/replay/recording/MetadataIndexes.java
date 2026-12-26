package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.manager.server.ServerVersion;
import lombok.Value;

@Value
class MetadataIndexes {
    int health;
    int baby;
    int sheepWool;
    int horseVariant;

    static MetadataIndexes of(ServerVersion version) {
        if (version.isOlderThan(ServerVersion.V_1_9)) return new MetadataIndexes(6, 12, 16, 20);
        if (version.isOlderThan(ServerVersion.V_1_10)) return new MetadataIndexes(6, 11, 12, 14);
        if (version.isOlderThan(ServerVersion.V_1_14)) return new MetadataIndexes(7, 12, 13, 15);
        if (version.isOlderThan(ServerVersion.V_1_15)) return new MetadataIndexes(8, 14, 15, 17);
        if (version.isOlderThan(ServerVersion.V_1_17)) return new MetadataIndexes(8, 15, 16, 18);
        if (version.isOlderThan(ServerVersion.V_1_19_4)) return new MetadataIndexes(9, 16, 17, 19);
        if (version.isOlderThan(ServerVersion.V_26_1)) return new MetadataIndexes(9, 16, 17, 18);
        return new MetadataIndexes(9, 16, 18, 19);
    }
}
