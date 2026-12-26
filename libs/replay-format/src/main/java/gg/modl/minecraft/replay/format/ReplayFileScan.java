package gg.modl.minecraft.replay.format;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;
import gg.modl.proto.modl.v1.ReplayBlockPalette;
import gg.modl.proto.modl.v1.ReplayBlockState;
import gg.modl.proto.modl.v1.ReplayEvent;
import gg.modl.proto.modl.v1.ReplayEventBatch;
import gg.modl.proto.modl.v1.ReplayFrame;
import gg.modl.proto.modl.v1.ReplayHeader;
import gg.modl.proto.modl.v1.ReplayStringTable;
import gg.modl.proto.modl.v1.ReplayWorldSection;

import java.io.IOException;

public final class ReplayFileScan implements ReplayFrameVisitor {
    static final String MISSING_END = "missing end frame";

    private static final String MALFORMED_STATES = "malformed section";
    private static final String MALFORMED_BIOMES = "malformed section biomes";
    private static final String MALFORMED_LIGHT = "malformed section light";
    private static final String MALFORMED_FRAME = "Replay frame is malformed";

    private final ReplayTables tables = new ReplayTables();
    private final FieldWalk walk = new FieldWalk(tables);
    private final IndexCheck sectionState = this::requireSectionState;
    private final IndexCheck sectionBiome = tables::requireString;
    private boolean started;
    private boolean ended;
    private int sections;
    private long events;
    private int keyframes;
    private int blockEntities;
    private int largestSectionState;
    private long worldBytes;
    private long eventTime;

    private ReplayFileScan() {
    }

    public static void scan(ReplayFileReader reader) throws IOException {
        ReplayFileScan scan = new ReplayFileScan();
        boolean scanned = true;
        while (scanned) {
            scanned = reader.scanNext(scan);
        }
        scan.finish();
    }

    static ReplayFrameCheck streaming() {
        return new Streaming(new ReplayFileScan());
    }

    static boolean isEndFrame(byte[] frame) {
        try {
            return WireFormat.getTagFieldNumber(CodedInputStream.newInstance(frame).readTag()) == ReplayFrame.END_FIELD_NUMBER;
        } catch (IOException malformed) {
            return false;
        }
    }

    @Override
    public void visit(CodedInputStream frame) throws IOException {
        if (ended) throw problem("data after the end frame");
        int tag = frame.readTag();
        if (tag == 0 || WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) throw problem("malformed frame");
        int kind = WireFormat.getTagFieldNumber(tag);
        if (!started && kind != ReplayFrame.HEADER_FIELD_NUMBER) throw problem("missing header");
        int outer = frame.pushLimit(frame.readRawVarint32());
        visitBody(kind, frame);
        frame.popLimit(outer);
        if (frame.readTag() != 0) throw problem("malformed frame");
    }

    private void finish() throws ReplayFormatException {
        if (!started) throw problem("empty replay");
        if (!ended) throw problem(MISSING_END);
    }

    private void visitBody(int kind, CodedInputStream body) throws IOException {
        switch (kind) {
            case ReplayFrame.HEADER_FIELD_NUMBER:
                header(body);
                break;
            case ReplayFrame.STRINGS_FIELD_NUMBER:
                tables.addStrings(strings(body));
                break;
            case ReplayFrame.BLOCK_PALETTE_FIELD_NUMBER:
                tables.addBlockStates(palette(body));
                break;
            case ReplayFrame.SECTION_FIELD_NUMBER:
                section(body);
                break;
            case ReplayFrame.BLOCK_ENTITY_FIELD_NUMBER:
                blockEntity(body);
                break;
            case ReplayFrame.KEYFRAME_FIELD_NUMBER:
                keyframes = bounded(keyframes + 1L, ReplayLimits.MAX_KEYFRAMES, "too many keyframes");
                rest(body, ReplayRules.KEYFRAME);
                break;
            case ReplayFrame.EVENTS_FIELD_NUMBER:
                eventBatch(body);
                break;
            case ReplayFrame.END_FIELD_NUMBER:
                rest(body, ReplayRules.END);
                ended = true;
                break;
            default:
                throw problem("unknown frame");
        }
    }

    private void header(CodedInputStream body) throws IOException {
        if (started) throw problem("second header");
        started = true;
        int version = 0;
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (is(tag, ReplayHeader.FORMAT_VERSION_FIELD_NUMBER, WireFormat.WIRETYPE_VARINT)) version = body.readUInt32();
            else seen |= walk.field(body, ReplayRules.HEADER, tag);
        }
        walk.finish(ReplayRules.HEADER, seen);
        if (version != ReplayFileFormat.FORMAT_VERSION) throw problem("header version mismatch");
    }

    private int strings(CodedInputStream body) throws IOException {
        int count = 0;
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (WireFormat.getTagFieldNumber(tag) == ReplayStringTable.VALUES_FIELD_NUMBER) count++;
            seen |= walk.field(body, ReplayRules.STRINGS, tag);
        }
        walk.finish(ReplayRules.STRINGS, seen);
        return count;
    }

    private int palette(CodedInputStream body) throws IOException {
        boolean leading = tables.isPaletteEmpty();
        int count = 0;
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (WireFormat.getTagFieldNumber(tag) == ReplayBlockPalette.STATES_FIELD_NUMBER) count++;
            if (leading && is(tag, ReplayBlockPalette.STATES_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED)) {
                leading = false;
                leadingState(body);
            } else {
                seen |= walk.field(body, ReplayRules.PALETTE, tag);
            }
        }
        walk.finish(ReplayRules.PALETTE, seen);
        return count;
    }

    private void leadingState(CodedInputStream body) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        String name = "";
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (is(tag, ReplayBlockState.NAME_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED)) name = FieldWalk.text(body);
            else seen |= walk.field(body, ReplayRules.BLOCK_STATE, tag);
        }
        walk.finish(ReplayRules.BLOCK_STATE, seen);
        body.popLimit(outer);
        tables.requireLeadingAir(name);
    }

    private void section(CodedInputStream body) throws IOException {
        sections = bounded(sections + 1L, ReplayLimits.MAX_SECTIONS, "too many sections");
        largestSectionState = 0;
        int blocks = 0;
        int biomes = 0;
        int skyLight = 0;
        int blockLight = 0;
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            switch (WireFormat.getTagFieldNumber(tag)) {
                case ReplayWorldSection.STATES_FIELD_NUMBER:
                    blocks = sectionIndexes(body, tag, blocks, ReplayLimits.SECTION_STATES, MALFORMED_STATES, sectionState);
                    break;
                case ReplayWorldSection.BIOMES_FIELD_NUMBER:
                    biomes = sectionIndexes(body, tag, biomes, ReplayLimits.BIOME_CELLS, MALFORMED_BIOMES, sectionBiome);
                    break;
                case ReplayWorldSection.SKY_LIGHT_FIELD_NUMBER:
                    skyLight = light(body, tag);
                    break;
                case ReplayWorldSection.BLOCK_LIGHT_FIELD_NUMBER:
                    blockLight = light(body, tag);
                    break;
                default:
                    seen |= walk.field(body, ReplayRules.SECTION, tag);
            }
        }
        walk.finish(ReplayRules.SECTION, seen);
        requireNoneOrWhole(blocks, ReplayLimits.SECTION_STATES, MALFORMED_STATES);
        requireNoneOrWhole(biomes, ReplayLimits.BIOME_CELLS, MALFORMED_BIOMES);
        chargeWorld(ReplayWorld.sectionBytes(largestSectionState, skyLight, blockLight, biomes));
    }

    private void requireSectionState(int index) throws ReplayFormatException {
        if (index == 0) return;
        tables.requireBlockState(index);
        largestSectionState = ReplayWorld.largerState(largestSectionState, index);
    }

    private void chargeWorld(long bytes) throws ReplayFormatException {
        worldBytes += bytes;
        if (worldBytes > ReplayLimits.MAX_WORLD_BYTES) throw problem("world sections too large");
    }

    private void blockEntity(CodedInputStream body) throws IOException {
        blockEntities = bounded(blockEntities + 1L, ReplayLimits.MAX_BLOCK_ENTITIES, "too many block entities");
        rest(body, ReplayRules.BLOCK_ENTITY);
    }

    private void eventBatch(CodedInputStream body) throws IOException {
        long start = 0;
        long elapsed = 0;
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (is(tag, ReplayEventBatch.START_MS_FIELD_NUMBER, WireFormat.WIRETYPE_VARINT)) {
                start = Integer.toUnsignedLong(body.readUInt32());
            } else if (is(tag, ReplayEventBatch.EVENTS_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED)) {
                if (++events > ReplayLimits.MAX_EVENTS) throw problem("too many events");
                elapsed += event(body);
            } else {
                seen |= walk.field(body, ReplayRules.EVENT_BATCH, tag);
            }
        }
        walk.finish(ReplayRules.EVENT_BATCH, seen);
        if (start < eventTime) throw problem("event batches out of order");
        eventTime = start + elapsed;
    }

    private long event(CodedInputStream body) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        long delta = 0;
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            if (is(tag, ReplayEvent.DELTA_MS_FIELD_NUMBER, WireFormat.WIRETYPE_VARINT)) {
                delta = Integer.toUnsignedLong(body.readUInt32());
            } else if (is(tag, ReplayEvent.BLOCK_ENTITY_FIELD_NUMBER, WireFormat.WIRETYPE_LENGTH_DELIMITED)) {
                int entity = body.pushLimit(body.readRawVarint32());
                blockEntity(body);
                body.popLimit(entity);
            } else {
                seen |= walk.field(body, ReplayRules.EVENT, tag);
            }
        }
        walk.finish(ReplayRules.EVENT, seen);
        body.popLimit(outer);
        return delta;
    }

    private void rest(CodedInputStream body, MessageRules rules) throws IOException {
        int seen = 0;
        for (int tag = body.readTag(); tag != 0; tag = body.readTag()) {
            seen |= walk.field(body, rules, tag);
        }
        walk.finish(rules, seen);
    }

    private static int sectionIndexes(CodedInputStream body, int tag, int counted, int whole, String problem, IndexCheck check) throws IOException {
        int read;
        int wireType = WireFormat.getTagWireType(tag);
        if (wireType == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
            read = packedSectionIndexes(body, whole - counted, check);
        } else if (wireType == WireFormat.WIRETYPE_VARINT) {
            check.require(body.readUInt32());
            read = 1;
        } else {
            throw problem(problem);
        }
        return bounded((long) counted + read, whole, problem);
    }

    private static int packedSectionIndexes(CodedInputStream body, int allowed, IndexCheck check) throws IOException {
        int outer = body.pushLimit(body.readRawVarint32());
        int count = 0;
        while (!body.isAtEnd() && count <= allowed) {
            check.require(body.readUInt32());
            count++;
        }
        body.skipRawBytes(body.getBytesUntilLimit());
        body.popLimit(outer);
        return count;
    }

    private static int light(CodedInputStream body, int tag) throws IOException {
        if (WireFormat.getTagWireType(tag) != WireFormat.WIRETYPE_LENGTH_DELIMITED) throw problem(MALFORMED_LIGHT);
        int length = body.readRawVarint32();
        requireNoneOrWhole(length, ReplayLimits.SECTION_LIGHT_BYTES, MALFORMED_LIGHT);
        body.skipRawBytes(length);
        return length;
    }

    private static boolean is(int tag, int field, int wireType) {
        return WireFormat.getTagFieldNumber(tag) == field && WireFormat.getTagWireType(tag) == wireType;
    }

    private static void requireNoneOrWhole(int count, int whole, String problem) throws ReplayFormatException {
        if (count != 0 && count != whole) throw problem(problem);
    }

    private static int bounded(long value, int limit, String problem) throws ReplayFormatException {
        if (value > limit) throw problem(problem);
        return (int) value;
    }

    private static ReplayFormatException problem(String problem) {
        return new ReplayFormatException(problem);
    }

    private static final class Streaming implements ReplayFrameCheck {
        private final ReplayFileScan scan;

        private Streaming(ReplayFileScan scan) {
            this.scan = scan;
        }

        @Override
        public void accept(byte[] frame) throws ReplayFormatException {
            if (isEndFrame(frame)) throw problem("end frame outside the end of the file");
            visit(frame);
        }

        @Override
        public void acceptEnd(byte[] frame) throws ReplayFormatException {
            visit(frame);
        }

        private void visit(byte[] frame) throws ReplayFormatException {
            try {
                scan.visit(CodedInputStream.newInstance(frame));
            } catch (ReplayFormatException refused) {
                throw refused;
            } catch (IOException malformed) {
                throw new ReplayFormatException(MALFORMED_FRAME, malformed);
            }
        }

        @Override
        public void finish() throws ReplayFormatException {
            scan.finish();
        }
    }

    private interface IndexCheck {
        void require(int index) throws ReplayFormatException;
    }
}
