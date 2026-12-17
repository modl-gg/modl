package gg.modl.minecraft.replay.recording;

final class DeflaterPool implements AutoCloseable {
    private final CodecPool<Compressor> compressors;

    DeflaterPool(int capacity) {
        this.compressors = new CodecPool<>(capacity, Compressor::new, Compressor::reset, Compressor::end);
    }

    byte[] deflate(byte[] raw) {
        Compressor compressor = compressors.acquire();
        try {
            return compressor.deflate(raw);
        } finally {
            compressors.recycle(compressor);
        }
    }

    int idleCount() {
        return compressors.idleCount();
    }

    @Override
    public void close() {
        compressors.close();
    }
}
