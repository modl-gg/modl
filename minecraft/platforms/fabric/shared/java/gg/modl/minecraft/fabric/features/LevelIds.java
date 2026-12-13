package gg.modl.minecraft.fabric.features;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

final class LevelIds {
    private LevelIds() {
    }

    static UUID uuidOf(String levelId) {
        return UUID.nameUUIDFromBytes(levelId.getBytes(StandardCharsets.UTF_8));
    }
}
