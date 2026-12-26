package gg.modl.minecraft.replay.format;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

final class LegacyReplayScan {
    private static final int FIRST_VERSION = 1;
    private static final int ENCHANTMENT_VERSION = 3;
    private static final int RECORD_LENGTH_VERSION = 4;
    private static final int FIRST_RECORD = 0x01;
    private static final int CHAT_RECORD = 0x09;
    private static final int LAST_RECORD = 0x11;
    private static final int MAX_SNAPSHOT_BLOCKS = 16_000_000;
    private static final int UUID_BYTES = 16;
    private static final int POSITION_BYTES = 3 * Float.BYTES;
    private static final int LEGACY_ANGLE_BYTES = Short.BYTES;
    private static final int MAX_ANIMATION = 4;
    private static final int SECTION_XZ_BITS = 22;
    private static final int SECTION_Y_BITS = 9;
    private static final long SECTION_BYTES = ReplayWorld.sectionBytes(ReplayLimits.MAX_COMPACT_STATE, 0, 0, 0);
    private static final String TRUNCATED = "Replay file is truncated";
    private static final String RECORD_LENGTH = "Replay record length does not match its contents";

    private final InputStream source;
    private final LegacyRecordSink sink;
    private final byte[] skipped = new byte[4096];
    private final Set<Integer> blockIds = new HashSet<>();
    private final Set<Long> sections = new HashSet<>();
    private long position;
    private long events;
    private long worldBytes;
    private int version;

    private LegacyReplayScan(InputStream source, LegacyRecordSink sink) {
        this.source = source;
        this.sink = sink;
    }

    static int scan(InputStream decoded, LegacyRecordSink sink) throws IOException {
        LegacyReplayScan scan = new LegacyReplayScan(decoded, sink);
        scan.header();
        scan.snapshot();
        scan.records();
        return scan.version;
    }

    static boolean isKnown(int type) {
        return type >= FIRST_RECORD && type <= LAST_RECORD;
    }

    static boolean isChat(int type) {
        return type == CHAT_RECORD;
    }

    static ReplayFormatException unsupported(int version) {
        return new ReplayFormatException("Unsupported replay format version " + version);
    }

    private void header() throws IOException {
        for (byte expected : ReplayFileFormat.magic()) {
            if (u8() != (expected & 0xFF)) throw new ReplayFormatException("Not a modl replay file");
        }
        version = u16();
        if (version < FIRST_VERSION || version >= ReplayFileFormat.FORMAT_VERSION) throw unsupported(version);
        skip(Long.BYTES);
        skip(u16());
        skip(4L * Integer.BYTES);
    }

    private void snapshot() throws IOException {
        int blocks = i32();
        if (blocks < 0 || blocks > MAX_SNAPSHOT_BLOCKS) throw new ReplayFormatException("invalid snapshot size");
        for (int index = 0; index < blocks; index++) {
            int x = i32();
            int y = i16();
            int z = i32();
            int blockId = i32();
            if (blockId == 0) continue;
            requireBlockId(blockId);
            requireBlock(x, y, z);
            placeSection(x, y, z);
        }
    }

    private void records() throws IOException {
        boolean lengths = version >= RECORD_LENGTH_VERSION;
        while (true) {
            sink.boundary();
            int type = source.read();
            if (type < 0) return;
            sink.record(type);
            position++;
            i32();
            long length = lengths ? u16() : 0;
            long start = position;
            boolean known = isKnown(type);
            if (known) record(type);
            if (lengths) skipTo(start + length);
            else if (!known) return;
            if (events > ReplayLimits.MAX_EVENTS) throw new ReplayFormatException("too many events");
        }
    }

    private void record(int type) throws IOException {
        switch (type) {
            case 0x01:
                blockChange();
                events++;
                return;
            case 0x02:
                skip(Integer.BYTES + Short.BYTES + POSITION_BYTES);
                skip(u16());
                events++;
                return;
            case 0x03:
                skip(Integer.BYTES + POSITION_BYTES + 2L * angleBytes());
                events++;
                return;
            case 0x04:
                skip(Integer.BYTES);
                events++;
                return;
            case 0x05:
                skip(UUID_BYTES);
                skip(u8());
                skip(POSITION_BYTES + 2L * angleBytes());
                skip(u16());
                events += 2;
                return;
            case 0x06:
                skip(UUID_BYTES + POSITION_BYTES + 2L * angleBytes());
                events++;
                return;
            case 0x07:
                skip(UUID_BYTES);
                events++;
                return;
            case 0x08:
                skip(UUID_BYTES);
                if (u8() <= MAX_ANIMATION) events++;
                return;
            case CHAT_RECORD:
                skip(UUID_BYTES);
                skip(u16());
                events++;
                return;
            case 0x0a:
                skip(UUID_BYTES);
                skip(u8());
                events++;
                return;
            case 0x0b:
                equipment();
                events++;
                return;
            case 0x0c:
                skip(UUID_BYTES + Float.BYTES + Byte.BYTES + Float.BYTES);
                events++;
                return;
            case 0x0d:
                skip(UUID_BYTES);
                int effects = u8();
                skip((long) effects * (Byte.BYTES + Byte.BYTES + Integer.BYTES));
                events += effects;
                return;
            case 0x0e:
                inventory();
                events++;
                return;
            case 0x0f:
                skip(UUID_BYTES);
                skip(i32());
                events++;
                return;
            case 0x10:
            case 0x11:
                skip(UUID_BYTES + Integer.BYTES + Short.BYTES + Integer.BYTES + Integer.BYTES);
                return;
            default:
                throw new IllegalArgumentException("Unknown replay record " + type);
        }
    }

    private void blockChange() throws IOException {
        int x = i32();
        int y = i16();
        int z = i32();
        requireBlock(x, y, z);
        int blockId = i32();
        if (blockId != 0) requireBlockId(blockId);
    }

    private void equipment() throws IOException {
        skip(UUID_BYTES);
        int pieces = u8();
        for (int index = 0; index < pieces; index++) {
            skip(Byte.BYTES);
            skip(u8());
            enchantments();
        }
    }

    private void inventory() throws IOException {
        skip(UUID_BYTES + Byte.BYTES);
        int slots = u8();
        for (int index = 0; index < slots; index++) {
            skip(Byte.BYTES);
            skip(u16());
            skip(Byte.BYTES);
            enchantments();
        }
    }

    private void enchantments() throws IOException {
        if (version < ENCHANTMENT_VERSION) return;
        int count = u8();
        for (int index = 0; index < count; index++) {
            skip(u8());
            skip(Byte.BYTES);
        }
    }

    private int angleBytes() {
        return version >= RECORD_LENGTH_VERSION ? Float.BYTES : LEGACY_ANGLE_BYTES;
    }

    private void requireBlockId(int blockId) throws ReplayFormatException {
        blockIds.add(blockId);
        if (blockIds.size() > ReplayLimits.MAX_COMPACT_STATE) throw new ReplayFormatException("too many block states");
    }

    private static void requireBlock(int x, int y, int z) throws ReplayFormatException {
        boolean inWorld = ReplayWorld.isBlockXzInWorld(x) && ReplayWorld.isBlockYInWorld(y) && ReplayWorld.isBlockXzInWorld(z);
        if (!inWorld) throw new ReplayFormatException(ValueRule.BLOCK_OUTSIDE);
    }

    private void placeSection(int x, int y, int z) throws ReplayFormatException {
        long key = sectionKey(ReplayLimits.sectionOf(x), ReplayLimits.sectionOf(y), ReplayLimits.sectionOf(z));
        if (sections.contains(key)) return;
        if (sections.size() >= ReplayLimits.MAX_SECTIONS) throw new ReplayFormatException("too many sections");
        sections.add(key);
        worldBytes += SECTION_BYTES;
        if (worldBytes > ReplayLimits.MAX_WORLD_BYTES) throw new ReplayFormatException("world sections too large");
    }

    private static long sectionKey(int sectionX, int sectionY, int sectionZ) {
        long xzMask = (1L << SECTION_XZ_BITS) - 1;
        long yMask = (1L << SECTION_Y_BITS) - 1;
        return ((sectionX & xzMask) << (SECTION_XZ_BITS + SECTION_Y_BITS)) | ((sectionZ & xzMask) << SECTION_Y_BITS) | (sectionY & yMask);
    }

    private int u8() throws IOException {
        int value = source.read();
        if (value < 0) throw new ReplayFormatException(TRUNCATED);
        position++;
        return value;
    }

    private int u16() throws IOException {
        return (u8() << Byte.SIZE) | u8();
    }

    private int i16() throws IOException {
        return (short) u16();
    }

    private int i32() throws IOException {
        return (u16() << Short.SIZE) | u16();
    }

    private void skip(long count) throws IOException {
        if (count < 0) throw new ReplayFormatException(TRUNCATED);
        skipExactly(count, TRUNCATED);
    }

    private void skipTo(long end) throws IOException {
        if (position > end) throw new ReplayFormatException(RECORD_LENGTH);
        skipExactly(end - position, RECORD_LENGTH);
    }

    private void skipExactly(long count, String shortfall) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            int read = source.read(skipped, 0, (int) Math.min(remaining, skipped.length));
            if (read < 0) throw new ReplayFormatException(shortfall);
            remaining -= read;
            position += read;
        }
    }
}
