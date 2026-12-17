package gg.modl.minecraft.replay.recording;

import gg.modl.minecraft.replay.format.ReplayLimits;
import lombok.Getter;
import org.jspecify.annotations.Nullable;

@Getter
final class DecodedSection {
    private final int sectionY;
    private int @Nullable [] states;
    private byte @Nullable [] skyLight;
    private byte @Nullable [] blockLight;
    private int @Nullable [] biomes;

    DecodedSection(int sectionY, int @Nullable [] states) {
        this.sectionY = sectionY;
        this.states = states;
    }

    int stateAt(int index) {
        int[] current = states;
        return current == null ? 0 : current[index];
    }

    void set(int index, int state) {
        int[] current = states;
        if (current == null) {
            if (state == 0) return;
            current = new int[ReplayLimits.SECTION_STATES];
            states = current;
        }
        current[index] = state;
    }

    void light(byte @Nullable [] sky, byte @Nullable [] block) {
        if (sky != null && sky.length == ReplayLimits.SECTION_LIGHT_BYTES) skyLight = sky;
        if (block != null && block.length == ReplayLimits.SECTION_LIGHT_BYTES) blockLight = block;
    }

    void biomes(int[] ids) {
        if (ids.length == ReplayLimits.BIOME_CELLS) biomes = ids;
    }

    boolean isAir() {
        int[] current = states;
        if (current == null) return true;
        for (int state : current) {
            if (state != 0) return false;
        }
        return true;
    }

    boolean isEmpty() {
        return isAir() && skyLight == null && blockLight == null;
    }
}
