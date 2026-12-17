package gg.modl.minecraft.replay.recording;

import java.util.Arrays;
import java.util.zip.Deflater;

final class Compressor {
    static final int INITIAL_OUTPUT_BYTES = 16 * 1024;
    static final int MAX_KEPT_OUTPUT_BYTES = 256 * 1024;

    private final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
    private byte[] output = new byte[INITIAL_OUTPUT_BYTES];

    byte[] deflate(byte[] raw) {
        deflater.setInput(raw);
        deflater.finish();
        int length = 0;
        while (!deflater.finished()) {
            if (length == output.length) output = Arrays.copyOf(output, output.length * 2);
            length += deflater.deflate(output, length, output.length - length);
        }
        return Arrays.copyOf(output, length);
    }

    int outputCapacity() {
        return output.length;
    }

    void reset() {
        deflater.reset();
        if (output.length > MAX_KEPT_OUTPUT_BYTES) output = new byte[INITIAL_OUTPUT_BYTES];
    }

    void end() {
        deflater.end();
    }
}
