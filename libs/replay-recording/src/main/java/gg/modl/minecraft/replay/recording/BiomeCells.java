package gg.modl.minecraft.replay.recording;

import com.github.retrooper.packetevents.protocol.world.chunk.palette.DataPalette;
import org.jspecify.annotations.Nullable;

final class BiomeCells {
    private static final int CELL_SHIFT = 2;
    static final int PER_AXIS = 1 << CELL_SHIFT;

    private BiomeCells() {
    }

    static int[] of(@Nullable DataPalette palette) {
        if (palette == null) return new int[0];
        int stride = 1 << Math.max(0, palette.paletteType.getBitShift() - CELL_SHIFT);
        int offset = stride / 2;
        int[] ids = new int[PER_AXIS * PER_AXIS * PER_AXIS];
        for (int y = 0; y < PER_AXIS; y++) {
            for (int z = 0; z < PER_AXIS; z++) {
                for (int x = 0; x < PER_AXIS; x++) {
                    ids[(y * PER_AXIS + z) * PER_AXIS + x] = palette.get(x * stride + offset, y * stride + offset, z * stride + offset);
                }
            }
        }
        return ids;
    }
}
