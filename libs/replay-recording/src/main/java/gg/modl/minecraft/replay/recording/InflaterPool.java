package gg.modl.minecraft.replay.recording;

import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

final class InflaterPool implements AutoCloseable {
    private final CodecPool<Inflater> inflaters;

    InflaterPool(int capacity) {
        this.inflaters = new CodecPool<>(capacity, Inflater::new, Inflater::reset, Inflater::end);
    }

    byte[] inflate(byte[] compressed, int rawLength) throws DataFormatException {
        Inflater inflater = inflaters.acquire();
        try {
            inflater.setInput(compressed);
            byte[] raw = new byte[rawLength];
            int offset = 0;
            while (offset < rawLength && !inflater.finished()) {
                int n = inflater.inflate(raw, offset, rawLength - offset);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
                offset += n;
            }
            if (offset != rawLength) throw new DataFormatException("Stored packet is truncated");
            return raw;
        } finally {
            inflaters.recycle(inflater);
        }
    }

    int idleCount() {
        return inflaters.idleCount();
    }

    @Override
    public void close() {
        inflaters.close();
    }
}
