package gg.modl.minecraft.replay.format;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

final class LegacyReplayFiles {
    static final int REMOVE_ENTITY = 0x04;
    static final int BLOCK_CHANGE = 0x01;
    static final int CHAT = 0x09;
    static final int EFFECTS = 0x0d;

    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final DataOutputStream out = new DataOutputStream(bytes);
    private final boolean recordLengths;

    private LegacyReplayFiles(boolean recordLengths) {
        this.recordLengths = recordLengths;
    }

    static LegacyReplayFiles version(int version) {
        LegacyReplayFiles file = new LegacyReplayFiles(version >= 4);
        file.raw(ReplayFileFormat.magic()).u16(version).i64(0).text("1.20.4").i32(0).i32(0).i32(0).i32(64);
        return file;
    }

    static LegacyReplayFiles withBlocks(int version, int[][] blocks) {
        LegacyReplayFiles file = version(version).i32(blocks.length);
        for (int[] block : blocks) file.i32(block[0]).u16(block[1]).i32(block[2]).i32(block[3]);
        return file;
    }

    static LegacyReplayFiles empty(int version) {
        return version(version).i32(0);
    }

    LegacyReplayFiles record(int type, LegacyReplayFiles payload) {
        return record(type, payload, payload.bytes.size());
    }

    LegacyReplayFiles record(int type, LegacyReplayFiles payload, int declaredLength) {
        u8(type).i32(0);
        if (recordLengths) u16(declaredLength);
        return raw(payload.bytes());
    }

    static LegacyReplayFiles payload() {
        return new LegacyReplayFiles(false);
    }

    LegacyReplayFiles chat(String text) {
        return record(CHAT, payload().i64(1).i64(2).text(text));
    }

    LegacyReplayFiles u8(int value) {
        return write(() -> out.writeByte(value));
    }

    LegacyReplayFiles u16(int value) {
        return write(() -> out.writeShort(value));
    }

    LegacyReplayFiles i32(int value) {
        return write(() -> out.writeInt(value));
    }

    LegacyReplayFiles i64(long value) {
        return write(() -> out.writeLong(value));
    }

    LegacyReplayFiles text(String value) {
        byte[] encoded = value.getBytes(StandardCharsets.UTF_8);
        return u16(encoded.length).raw(encoded);
    }

    LegacyReplayFiles raw(byte[] value) {
        return write(() -> out.write(value));
    }

    byte[] bytes() {
        return bytes.toByteArray();
    }

    byte[] gzipped() {
        return gzip(bytes());
    }

    static byte[] gzip(byte[] content) {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return compressed.toByteArray();
    }

    private LegacyReplayFiles write(Write write) {
        try {
            write.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return this;
    }

    private interface Write {
        void run() throws IOException;
    }
}
